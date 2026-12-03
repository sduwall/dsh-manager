package com.dsh.manager.service.system;

import com.dsh.manager.config.CentrifugoProperties;
import com.dsh.manager.domain.vo.SystemStatusVO;
import com.dsh.manager.service.audit.AsyncAuditWriter;
import com.dsh.manager.service.audit.AuditService;
import com.dsh.manager.service.push.CentrifugoService;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.lang.management.ThreadMXBean;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDateTime;

/**
 * 运行状态体检：数据库 / Redis / Centrifugo / JVM / 磁盘 / 审计队列。
 *
 * <p>每一项都是「快速探测 + 超时兜底」，任何一项失败都不抛异常，只在结果里标 DOWN，
 * 否则状态页本身就会因为依赖不可用而 500，失去诊断意义。
 *
 * <p>Redis 与 Centrifugo 是可选依赖：没配置时标 SKIP 而不是 DOWN，
 * 避免在单机部署上误报「系统不健康」。
 */
@Slf4j
@Service
public class SystemStatusService {

    /** 外部探测超时（毫秒），避免 Redis/Centrifugo 挂住把状态页拖死。 */
    private static final long PROBE_TIMEOUT_MS = 2000;

    private final DataSource dataSource;
    private final ObjectProvider<StringRedisTemplate> redisProvider;
    private final CentrifugoProperties centrifugoProperties;
    private final CentrifugoService centrifugoService;
    private final AuditService auditService;
    private final AsyncAuditWriter auditWriter;
    private final DependencyProbeService dependencyProbe;

    public SystemStatusService(DataSource dataSource,
                               ObjectProvider<StringRedisTemplate> redisProvider,
                               CentrifugoProperties centrifugoProperties,
                               CentrifugoService centrifugoService,
                               AuditService auditService,
                               AsyncAuditWriter auditWriter,
                               DependencyProbeService dependencyProbe) {
        this.dataSource = dataSource;
        this.redisProvider = redisProvider;
        this.centrifugoProperties = centrifugoProperties;
        this.centrifugoService = centrifugoService;
        this.auditService = auditService;
        this.auditWriter = auditWriter;
        this.dependencyProbe = dependencyProbe;
    }

    public SystemStatusVO snapshot() {
        SystemStatusVO vo = new SystemStatusVO();
        vo.setGeneratedAt(LocalDateTime.now());
        vo.setUptimeSeconds(ManagementFactory.getRuntimeMXBean().getUptime() / 1000);
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        vo.setHeapUsedMb((heap.getUsed()) / 1024 / 1024);
        vo.setHeapMaxMb(heap.getMax() / 1024 / 1024);
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        vo.setThreadCount(threads.getThreadCount());

        checkDb(vo);
        checkRedis(vo);
        checkCentrifugo(vo);
        checkDisk(vo);

        // 多节点部署：MySQL 主从 / Redis Cluster 的其他节点由配置清单驱动逐节点探测，
        // 只配了入口的旧部署不会多出检查项。
        vo.getChecks().addAll(dependencyProbe.probeDatabaseNodes());
        vo.getChecks().addAll(dependencyProbe.probeRedisNodes());

        vo.setAuditQueueBacklog(auditWriter.backlog());
        try {
            vo.setAuditFail24h(auditService.countFailSince(LocalDateTime.now().minusHours(24)));
        } catch (Exception e) {
            vo.setAuditFail24h(0);
        }
        vo.getChecks().add(new SystemStatusVO.Check("审计异步队列", "OK",
                "积压 " + vo.getAuditQueueBacklog() + " 条；近 24h 失败请求 " + vo.getAuditFail24h() + " 次", null));
        return vo;
    }

    private void checkDb(SystemStatusVO vo) {
        long start = System.currentTimeMillis();
        try (Connection conn = dataSource.getConnection(); Statement st = conn.createStatement()) {
            st.setQueryTimeout((int) Math.max(1, PROBE_TIMEOUT_MS / 1000));
            st.execute("SELECT 1");
            long cost = System.currentTimeMillis() - start;
            vo.setDbOk(true);
            vo.setDbLatencyMs(cost);
            if (dataSource instanceof HikariDataSource hikari) {
                vo.setDbPoolActive(hikari.getHikariPoolMXBean() == null ? null
                        : hikari.getHikariPoolMXBean().getActiveConnections());
                vo.setDbPoolIdle(hikari.getHikariPoolMXBean() == null ? null
                        : hikari.getHikariPoolMXBean().getIdleConnections());
                vo.setDbPoolMax(hikari.getMaximumPoolSize());
            }
            String detail = "连接正常" + (vo.getDbPoolMax() == null ? ""
                    : "；连接池 " + vo.getDbPoolActive() + "/" + vo.getDbPoolMax());
            vo.getChecks().add(new SystemStatusVO.Check("数据库（本实例入口）", "OK", detail, cost));
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            vo.setDbOk(false);
            vo.setDbLatencyMs(cost);
            vo.getChecks().add(new SystemStatusVO.Check("数据库（本实例入口）", "DOWN", e.getMessage(), cost));
        }
    }

    private void checkRedis(SystemStatusVO vo) {
        StringRedisTemplate template = redisProvider.getIfAvailable();
        boolean configured = template != null;
        vo.setRedisConfigured(configured);
        if (!configured) {
            vo.getChecks().add(new SystemStatusVO.Check("Redis（本实例入口）", "SKIP", "未启用 Redis（可选依赖）", null));
            return;
        }
        long start = System.currentTimeMillis();
        try {
            String pong = template.execute((RedisCallback<String>) conn -> conn.ping());
            long cost = System.currentTimeMillis() - start;
            vo.setRedisOk(true);
            vo.setRedisLatencyMs(cost);
            vo.getChecks().add(new SystemStatusVO.Check("Redis（本实例入口）", "OK", "PING → " + pong, cost));
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            vo.setRedisOk(false);
            vo.setRedisLatencyMs(cost);
            vo.getChecks().add(new SystemStatusVO.Check("Redis（本实例入口）", "DOWN", e.getMessage(), cost));
        }
    }

    private void checkCentrifugo(SystemStatusVO vo) {
        boolean configured = centrifugoProperties.isConfigured();
        vo.setCentrifugoConfigured(configured);
        if (!configured) {
            vo.getChecks().add(new SystemStatusVO.Check("实时通道", "SKIP", "未配置 Centrifugo（可选依赖）", null));
            return;
        }
        long start = System.currentTimeMillis();
        try {
            boolean ok = centrifugoService.serverInfo() != null;
            long cost = System.currentTimeMillis() - start;
            vo.setCentrifugoOk(ok);
            vo.setCentrifugoLatencyMs(cost);
            vo.getChecks().add(new SystemStatusVO.Check("实时通道", ok ? "OK" : "WARN",
                    ok ? "Centrifugo /api/info 正常" : "Centrifugo 未返回数据（客户端将退化为轮询）", cost));
        } catch (Exception e) {
            long cost = System.currentTimeMillis() - start;
            vo.setCentrifugoOk(false);
            vo.setCentrifugoLatencyMs(cost);
            vo.getChecks().add(new SystemStatusVO.Check("实时通道", "WARN", e.getMessage(), cost));
        }
    }

    private void checkDisk(SystemStatusVO vo) {
        try {
            File root = new File(".").getAbsoluteFile();
            long total = root.getTotalSpace();
            long usable = root.getUsableSpace();
            vo.setDiskTotalMb(total / 1024 / 1024);
            vo.setDiskFreeMb(usable / 1024 / 1024);
            double usedRatio = total <= 0 ? 0 : 1.0 - (double) usable / total;
            String status = usedRatio > 0.9 ? "WARN" : "OK";
            vo.getChecks().add(new SystemStatusVO.Check("磁盘", status,
                    "剩余 " + vo.getDiskFreeMb() + " MB / 共 " + vo.getDiskTotalMb() + " MB", null));
        } catch (Exception e) {
            vo.getChecks().add(new SystemStatusVO.Check("磁盘", "DOWN", e.getMessage(), null));
        }
    }
}

