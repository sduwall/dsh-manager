package com.dsh.manager.service.system;

import com.dsh.manager.domain.entity.MonitorNode;
import com.dsh.manager.domain.vo.SystemStatusVO;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 依赖节点探测：把 MySQL / Redis 从「一个地址通不通」升级成「每个节点各自什么状态」。
 *
 * <p>节点清单来自 {@code tbl_monitor_node}（{@link MonitorNodeService}），管控端改完 10s 内生效，
 * 不需要重启；本实例的 Hikari 只连一个入口、Redis 只连一个地址，主从或集群里其他节点挂了
 * 原来的状态页依然全绿，等于没监控。
 *
 * <p>探测策略按「能不能拿到凭证」分层：
 * <ul>
 *   <li>MySQL：复用主数据源的账号密码，逐节点建连接执行 {@code SELECT 1}，能验到鉴权与库；</li>
 *   <li>Redis：走 RESP {@code PING}，需要认证的节点会返回 {@code -NOAUTH}，
 *       标 WARN 并说明「端口可达但需认证」，不会误报成宕机；</li>
 *   <li>拿不到凭证时退回 TCP 连通性探测，明细里写明只验了端口。</li>
 * </ul>
 *
 * <p>返回结构化 {@link SystemStatusVO.Dependency}：多实例聚合时按 kind+address 合并成一行业务视图。
 */
@Slf4j
@Service
public class DependencyProbeService {

    /** 单节点探测超时（毫秒）。节点多了也不会把状态页拖住：每个节点最多等这么久。 */
    private static final int PROBE_TIMEOUT_MS = 2000;

    private final MonitorNodeService nodeService;
    private final DataSource dataSource;
    /** 节点之间并行探测：10 台节点串行最坏要 20s，并行后一轮最多一个超时周期。 */
    private final ExecutorService probePool = Executors.newFixedThreadPool(6, r -> {
        Thread t = new Thread(r, "monitor-probe");
        t.setDaemon(true);
        return t;
    });

    public DependencyProbeService(MonitorNodeService nodeService, DataSource dataSource) {
        this.nodeService = nodeService;
        this.dataSource = dataSource;
    }

    @PreDestroy
    public void shutdown() {
        probePool.shutdownNow();
    }

    /** 逐节点探测 MySQL。 */
    public List<SystemStatusVO.Dependency> probeDatabaseNodes() {
        return probe("MYSQL");
    }

    /** 逐节点探测 Redis。 */
    public List<SystemStatusVO.Dependency> probeRedisNodes() {
        return probe("REDIS");
    }

    private List<SystemStatusVO.Dependency> probe(String nodeType) {
        List<MonitorNode> nodes = nodeService.listEnabled();
        if (nodes == null || nodes.isEmpty()) {
            return List.of();
        }
        List<CompletableFuture<SystemStatusVO.Dependency>> futures = new ArrayList<>();
        for (MonitorNode node : nodes) {
            if (!nodeType.equalsIgnoreCase(node.getNodeType())) {
                continue;
            }
            futures.add(CompletableFuture.supplyAsync(() -> probeOne(node), probePool));
        }
        List<SystemStatusVO.Dependency> rows = new ArrayList<>(futures.size());
        for (CompletableFuture<SystemStatusVO.Dependency> future : futures) {
            try {
                rows.add(future.join());
            } catch (Exception e) {
                rows.add(new SystemStatusVO.Dependency(nodeType, nodeType + " 节点", "", "WARN",
                        "探测任务异常：" + brief(e), null));
            }
        }
        return rows;
    }

    private SystemStatusVO.Dependency probeOne(MonitorNode node) {
        return "MYSQL".equalsIgnoreCase(node.getNodeType()) ? probeMySql(node) : probeRedis(node);
    }

    private SystemStatusVO.Dependency probeMySql(MonitorNode node) {
        String name = name("MySQL", node);
        String address = node.getHost() + ":" + node.getPort();
        HikariDataSource hikari = dataSource instanceof HikariDataSource h ? h : null;
        String user = hikari == null ? null : hikari.getUsername();
        String password = hikari == null ? null : hikari.getPassword();
        String jdbcUrl = hikari == null ? null : hikari.getJdbcUrl();
        long start = System.currentTimeMillis();
        if (!StringUtils.hasText(user)) {
            // 拿不到凭证：只验端口，别假装验过鉴权和库
            return tcpProbe("MYSQL", name, address, node, start, "未取到主数据源凭证，仅探测端口连通性");
        }
        String url = buildJdbcUrl(jdbcUrl, node.getHost(), node.getPort());
        try (Connection conn = DriverManager.getConnection(url, user, password);
             Statement st = conn.createStatement()) {
            st.setQueryTimeout(Math.max(1, PROBE_TIMEOUT_MS / 1000));
            st.execute("SELECT 1");
            long cost = System.currentTimeMillis() - start;
            return new SystemStatusVO.Dependency("MYSQL", name, address, "OK", "SELECT 1 正常", cost);
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            return new SystemStatusVO.Dependency("MYSQL", name, address, "DOWN", brief(e), cost);
        }
    }

    private SystemStatusVO.Dependency probeRedis(MonitorNode node) {
        String name = name("Redis", node);
        String address = node.getHost() + ":" + node.getPort();
        long start = System.currentTimeMillis();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(node.getHost(), node.getPort()), PROBE_TIMEOUT_MS);
            socket.setSoTimeout(PROBE_TIMEOUT_MS);
            OutputStream out = socket.getOutputStream();
            out.write("PING\r\n".getBytes(StandardCharsets.US_ASCII));
            out.flush();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            String line = reader.readLine();
            long cost = System.currentTimeMillis() - start;
            if (line == null) {
                return new SystemStatusVO.Dependency("REDIS", name, address, "WARN", "端口可达但未返回数据", cost);
            }
            if (line.startsWith("+PONG")) {
                return new SystemStatusVO.Dependency("REDIS", name, address, "OK", "PING 正常", cost);
            }
            if (line.startsWith("-NOAUTH") || line.startsWith("-ERR")) {
                // 可达但凭证不在本服务范围内，属于「需要人工确认」而不是「挂了」
                return new SystemStatusVO.Dependency("REDIS", name, address, "WARN", "端口可达，需要认证：" + trim(line), cost);
            }
            return new SystemStatusVO.Dependency("REDIS", name, address, "WARN", "非预期响应：" + trim(line), cost);
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            return new SystemStatusVO.Dependency("REDIS", name, address, "DOWN", brief(e), cost);
        }
    }

    private SystemStatusVO.Dependency tcpProbe(String kind, String name, String address, MonitorNode node,
                                               long start, String note) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(node.getHost(), node.getPort()), PROBE_TIMEOUT_MS);
            long cost = System.currentTimeMillis() - start;
            return new SystemStatusVO.Dependency(kind, name, address, "WARN", note + "（端口可达）", cost);
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            return new SystemStatusVO.Dependency(kind, name, address, "DOWN", brief(e), cost);
        }
    }

    /** 检查项名字带备注，故障时一眼知道是哪台节点。 */
    private static String name(String prefix, MonitorNode node) {
        String address = node.getHost() + ":" + node.getPort();
        return StringUtils.hasText(node.getLabel())
                ? prefix + " 节点 " + address + "（" + node.getLabel() + "）"
                : prefix + " 节点 " + address;
    }

    /**
     * 用主数据源的 JDBC 前缀与库名拼出目标节点的连接串：
     * 集群里各节点库名一致，账号也一致，只有 host:port 不同。
     */
    static String buildJdbcUrl(String primaryUrl, String host, int port) {
        String prefix = "jdbc:mysql://";
        String database = "";
        if (StringUtils.hasText(primaryUrl)) {
            int idx = primaryUrl.indexOf("//");
            if (idx > 0) {
                prefix = primaryUrl.substring(0, idx + 2);
            }
            String rest = idx > 0 ? primaryUrl.substring(idx + 2) : primaryUrl;
            int slash = rest.indexOf('/');
            if (slash >= 0) {
                String tail = rest.substring(slash + 1);
                int query = tail.indexOf('?');
                database = query >= 0 ? tail.substring(0, query) : tail;
            }
        }
        return prefix + host + ":" + port + "/" + database
                + "?connectTimeout=" + PROBE_TIMEOUT_MS + "&socketTimeout=" + PROBE_TIMEOUT_MS
                + "&useSSL=false&allowPublicKeyRetrieval=true";
    }

    private static String brief(Exception e) {
        String msg = e.getMessage();
        if (!StringUtils.hasText(msg)) {
            return e.getClass().getSimpleName();
        }
        return trim(msg);
    }

    private static String trim(String text) {
        String s = text.replace('\r', ' ').replace('\n', ' ').trim();
        return s.length() > 180 ? s.substring(0, 180) + "…" : s;
    }
}
