package com.dsh.manager.service.system;

import com.dsh.manager.config.DependencyMonitorProperties;
import com.dsh.manager.domain.vo.SystemStatusVO;
import com.zaxxer.hikari.HikariDataSource;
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

/**
 * 依赖节点探测：把 MySQL / Redis 从「一个地址通不通」升级成「每个节点各自什么状态」。
 *
 * <p>为什么需要：本实例的 Hikari 只连一个入口、Redis 只连一个地址，主从或集群里
 * 其他节点挂了，原来的状态页依然全绿，等于没监控。
 *
 * <p>探测策略按「能不能拿到凭证」分层：
 * <ul>
 *   <li>MySQL：复用主数据源的账号密码，逐节点建连接执行 {@code SELECT 1}，能验到鉴权与库；</li>
 *   <li>Redis：走 RESP {@code PING}，需要认证的节点会返回 {@code -NOAUTH}，
 *       标 WARN 并说明「端口可达但需认证」，不会误报成宕机；</li>
 *   <li>拿不到凭证时退回 TCP 连通性探测，明细里写明只验了端口。</li>
 * </ul>
 *
 * <p>清单为空时什么都不做，保持原有单入口检查的行为不变。
 */
@Slf4j
@Service
public class DependencyProbeService {

    private final DependencyMonitorProperties props;
    private final DataSource dataSource;

    public DependencyProbeService(DependencyMonitorProperties props, DataSource dataSource) {
        this.props = props;
        this.dataSource = dataSource;
    }

    /** 逐节点探测 MySQL；返回可直接拼进体检明细的检查项。 */
    public List<SystemStatusVO.Check> probeDatabaseNodes() {
        List<SystemStatusVO.Check> checks = new ArrayList<>();
        for (String raw : safe(props.getDbNodes())) {
            NodeSpec spec = NodeSpec.parse(raw);
            if (spec == null) {
                checks.add(new SystemStatusVO.Check("MySQL 节点（配置错误）", "WARN",
                        "无法解析节点配置：" + raw + "，应为 host:port#备注", null));
                continue;
            }
            checks.add(probeMySql(spec));
        }
        return checks;
    }

    /** 逐节点探测 Redis。 */
    public List<SystemStatusVO.Check> probeRedisNodes() {
        List<SystemStatusVO.Check> checks = new ArrayList<>();
        for (String raw : safe(props.getRedisNodes())) {
            NodeSpec spec = NodeSpec.parse(raw);
            if (spec == null) {
                checks.add(new SystemStatusVO.Check("Redis 节点（配置错误）", "WARN",
                        "无法解析节点配置：" + raw + "，应为 host:port#备注", null));
                continue;
            }
            checks.add(probeRedis(spec));
        }
        return checks;
    }

    private SystemStatusVO.Check probeMySql(NodeSpec spec) {
        String name = "MySQL 节点 " + spec.display();
        HikariDataSource hikari = dataSource instanceof HikariDataSource h ? h : null;
        String user = hikari == null ? null : hikari.getUsername();
        String password = hikari == null ? null : hikari.getPassword();
        String jdbcUrl = hikari == null ? null : hikari.getJdbcUrl();
        long start = System.currentTimeMillis();
        if (!StringUtils.hasText(user)) {
            // 拿不到凭证：只验端口，别假装验过鉴权和库
            return tcpProbe(name, spec, start, "未取到主数据源凭证，仅探测端口连通性");
        }
        String url = buildJdbcUrl(jdbcUrl, spec);
        try (Connection conn = DriverManager.getConnection(url, user, password);
             Statement st = conn.createStatement()) {
            st.setQueryTimeout(Math.max(1, props.getTimeoutMs() / 1000));
            st.execute("SELECT 1");
            long cost = System.currentTimeMillis() - start;
            return new SystemStatusVO.Check(name, "OK", "SELECT 1 正常", cost);
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            return new SystemStatusVO.Check(name, "DOWN", brief(e), cost);
        }
    }

    private SystemStatusVO.Check probeRedis(NodeSpec spec) {
        String name = "Redis 节点 " + spec.display();
        long start = System.currentTimeMillis();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(spec.host, spec.port), props.getTimeoutMs());
            socket.setSoTimeout(props.getTimeoutMs());
            OutputStream out = socket.getOutputStream();
            out.write("PING\r\n".getBytes(StandardCharsets.US_ASCII));
            out.flush();
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
            String line = reader.readLine();
            long cost = System.currentTimeMillis() - start;
            if (line == null) {
                return new SystemStatusVO.Check(name, "WARN", "端口可达但未返回数据", cost);
            }
            if (line.startsWith("+PONG")) {
                return new SystemStatusVO.Check(name, "OK", "PING 正常", cost);
            }
            if (line.startsWith("-NOAUTH") || line.startsWith("-ERR")) {
                // 可达但凭证不在本服务范围内，属于「需要人工确认」而不是「挂了」
                return new SystemStatusVO.Check(name, "WARN", "端口可达，需要认证：" + trim(line), cost);
            }
            return new SystemStatusVO.Check(name, "WARN", "非预期响应：" + trim(line), cost);
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            return new SystemStatusVO.Check(name, "DOWN", brief(e), cost);
        }
    }

    private SystemStatusVO.Check tcpProbe(String name, NodeSpec spec, long start, String note) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(spec.host, spec.port), props.getTimeoutMs());
            long cost = System.currentTimeMillis() - start;
            return new SystemStatusVO.Check(name, "WARN", note + "（端口可达）", cost);
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            return new SystemStatusVO.Check(name, "DOWN", brief(e), cost);
        }
    }

    /**
     * 用主数据源的 JDBC 前缀与库名拼出目标节点的连接串：
     * 集群里各节点库名一致，账号也一致，只有 host:port 不同。
     */
    static String buildJdbcUrl(String primaryUrl, NodeSpec spec) {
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
        return prefix + spec.host + ":" + spec.port + "/" + database
                + "?connectTimeout=2000&socketTimeout=2000&useSSL=false&allowPublicKeyRetrieval=true";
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

    private static List<String> safe(List<String> list) {
        return list == null ? List.of() : list;
    }

    /** 节点配置：{@code host:port} 或 {@code host:port#备注}。 */
    static final class NodeSpec {
        final String host;
        final int port;
        final String label;

        private NodeSpec(String host, int port, String label) {
            this.host = host;
            this.port = port;
            this.label = label;
        }

        static NodeSpec parse(String raw) {
            if (!StringUtils.hasText(raw)) {
                return null;
            }
            String value = raw.trim();
            String label = "";
            int hash = value.indexOf('#');
            if (hash >= 0) {
                label = value.substring(hash + 1).trim();
                value = value.substring(0, hash).trim();
            }
            int colon = value.lastIndexOf(':');
            if (colon <= 0 || colon == value.length() - 1) {
                return null;
            }
            String host = value.substring(0, colon).trim();
            String portText = value.substring(colon + 1).trim();
            int port;
            try {
                port = Integer.parseInt(portText);
            } catch (NumberFormatException e) {
                return null;
            }
            if (!StringUtils.hasText(host) || port <= 0 || port > 65535) {
                return null;
            }
            return new NodeSpec(host, port, label);
        }

        String display() {
            String base = host + ":" + port;
            return StringUtils.hasText(label) ? base + "（" + label + "）" : base;
        }
    }
}
