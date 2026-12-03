package com.dsh.manager.service.system;

import com.dsh.manager.domain.entity.InstanceStatus;
import com.dsh.manager.domain.vo.DependencyProbeVO;
import com.dsh.manager.domain.vo.DependencyVO;
import com.dsh.manager.domain.vo.InstanceOverviewVO;
import com.dsh.manager.domain.vo.InstanceStatusVO;
import com.dsh.manager.domain.vo.SystemStatusVO;
import com.dsh.manager.repository.InstanceStatusMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.web.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 后端实例注册与聚合：让「运行状态」页在多实例部署下仍然说人话。
 *
 * <p>每个实例每 15s 用自己的身份覆盖写一行心跳 + 最近一次体检快照；
 * 管控端读全表得到「都有哪些实例、各自健不健康」，点进去看某一台的体检明细。
 *
 * <p>为什么用心跳表而不是让管控端去拉各实例：JVM 堆、磁盘、连接池这些指标
 * 只有实例自己读得到，管理端没有远程采集通道；写库是最小改造。
 *
 * <p>已知边界：注册表本身依赖数据库，数据库整体不可用时所有实例都会显示离线，
 * 此时状态页也大概率打不开——这属于「监控与被监控同生共死」，可接受；
 * 要跨过这一点得外接 Prometheus 一类的独立采集端。
 */
@Slf4j
@Service
public class InstanceRegistryService implements ApplicationListener<WebServerInitializedEvent> {

    /** 心跳超过该时长视为离线；取 4 个心跳周期，容忍一次 GC/网络抖动。 */
    private static final Duration OFFLINE_AFTER = Duration.ofSeconds(60);

    /** 清理长时间离线实例的阈值（实例下线、机器回收后不再占列表）。 */
    private static final Duration RETENTION = Duration.ofDays(7);

    private final InstanceStatusMapper mapper;
    private final SystemStatusService statusService;
    private final ObjectMapper objectMapper;
    private final Environment environment;

    /** 进程启动时间：由 JVM 提供，比 Spring 启动完成时间更接近「服务何时起来」。 */
    private final LocalDateTime startedAt = LocalDateTime.ofInstant(
            Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime()), ZoneId.systemDefault());

    private volatile String instanceId = "unknown";
    /** 服务名：多类后端共用一个心跳表时，页面按它分组展示。 */
    private volatile String serviceName = "dsh-manager-backend";
    private volatile String hostname = "unknown";
    private volatile String ip = "";
    private volatile int port;
    private volatile String version = "dev";

    public InstanceRegistryService(InstanceStatusMapper mapper,
                                   SystemStatusService statusService,
                                   ObjectMapper objectMapper,
                                   Environment environment) {
        this.mapper = mapper;
        this.statusService = statusService;
        this.objectMapper = objectMapper;
        this.environment = environment;
        resolveIdentity();
    }

    /** 解析本实例身份；任何一项取不到都用可读的兜底值，不能让心跳因为环境问题停摆。 */
    private void resolveIdentity() {
        try {
            InetAddress local = InetAddress.getLocalHost();
            hostname = StringUtils.hasText(local.getHostName()) ? local.getHostName() : "unknown";
            ip = local.getHostAddress() == null ? "" : local.getHostAddress();
        } catch (Exception e) {
            log.warn("[Instance] 解析主机名失败，使用 unknown：{}", e.getMessage());
        }
        // 运行期真实端口优先（随机端口部署时 server.port 可能不是实际值）。
        String resolved = environment.getProperty("local.server.port",
                environment.getProperty("server.port", "8080"));
        port = parsePort(resolved);
        instanceId = hostname + ":" + port;
        String appName = environment.getProperty("spring.application.name");
        serviceName = StringUtils.hasText(appName) ? appName : "dsh-manager-backend";
        String jarVersion = getClass().getPackage() == null ? null
                : getClass().getPackage().getImplementationVersion();
        version = StringUtils.hasText(environment.getProperty("dsh.instance.version"))
                ? environment.getProperty("dsh.instance.version")
                : (StringUtils.hasText(jarVersion) ? jarVersion : "dev");
    }

    private static int parsePort(String raw) {
        try {
            return Integer.parseInt(raw == null ? "" : raw.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public String instanceId() {
        return instanceId;
    }

    /**
     * 端口以容器实际监听值为准：{@code server.port=0}（随机端口）时配置里没有真实值，
     * 只有 Web 容器起来后才能确定，否则同一台机器多开会被记成同一个 host:0。
     */
    @Override
    public void onApplicationEvent(WebServerInitializedEvent event) {
        int actual = event.getWebServer().getPort();
        if (actual > 0 && actual != port) {
            port = actual;
            instanceId = hostname + ":" + port;
            log.info("[Instance] 实例身份已更新为 {}", instanceId);
        }
    }

    /** 给实时快照补上「这是哪台机器」，前端据此标注数据来源。 */
    public SystemStatusVO localSnapshot() {
        SystemStatusVO vo = statusService.snapshot();
        decorate(vo);
        return vo;
    }

    private void decorate(SystemStatusVO vo) {
        vo.setInstanceId(instanceId);
        vo.setServiceName(serviceName);
        vo.setHostname(hostname);
        vo.setPort(port);
        vo.setVersion(version);
        vo.setStartTime(startedAt);
    }

    /**
     * 心跳：写自己的行。数据库不可用时只记 debug，不刷屏——
     * 那种情况下状态页本身也打不开，日志再多也帮不上忙。
     */
    @Scheduled(fixedDelayString = "${dsh.instance.heartbeat-ms:15000}",
            initialDelayString = "${dsh.instance.heartbeat-initial-delay-ms:8000}")
    public void heartbeat() {
        try {
            SystemStatusVO snapshot = localSnapshot();
            InstanceStatus row = new InstanceStatus();
            row.setInstanceId(instanceId);
            row.setServiceName(serviceName);
            row.setHostname(hostname);
            row.setIp(ip);
            row.setPort(port);
            row.setVersion(version);
            row.setStartTime(startedAt);
            row.setHeartbeatTime(LocalDateTime.now());
            row.setCreateTime(LocalDateTime.now());
            row.setSnapshotJson(objectMapper.writeValueAsString(snapshot));
            mapper.upsert(row);
        } catch (Exception e) {
            log.debug("[Instance] 心跳写入失败 instance={} err={}", instanceId, e.getMessage());
        }
    }

    /** 清理长期离线的实例（默认保留 7 天，便于事后回看是谁掉线了）。 */
    @Scheduled(cron = "${dsh.instance.cleanup-cron:0 25 4 * * ?}")
    public void cleanup() {
        try {
            int removed = mapper.deleteStale(LocalDateTime.now().minus(RETENTION));
            if (removed > 0) {
                log.info("[Instance] 清理过期实例心跳 {} 条", removed);
            }
        } catch (Exception e) {
            log.warn("[Instance] 清理过期实例心跳失败：{}", e.getMessage());
        }
    }

    /** 聚合视图：所有实例 + 整体结论。 */
    public InstanceOverviewVO overview() {
        InstanceOverviewVO overview = new InstanceOverviewVO();
        overview.setGeneratedAt(LocalDateTime.now());
        List<InstanceStatusVO> rows = new ArrayList<>();
        Map<String, Integer> versions = new TreeMap<>();
        int online = 0;
        boolean anyWarn = false;
        boolean anyDown = false;

        List<InstanceStatus> all;
        try {
            all = mapper.selectAllOrderByHeartbeat();
        } catch (Exception e) {
            // 读不到注册表时给一条可读的结论，别让页面直接 500。
            log.warn("[Instance] 读取实例列表失败：{}", e.getMessage());
            overview.setWorstStatus("UNKNOWN");
            return overview;
        }
        for (InstanceStatus row : all) {
            InstanceStatusVO vo = toVO(row);
            rows.add(vo);
            if (vo.isOnline()) {
                online++;
            }
            versions.merge(vo.getVersion() == null ? "unknown" : vo.getVersion(), 1, Integer::sum);
            if ("DOWN".equals(vo.getStatus())) {
                anyDown = true;
            } else if ("WARN".equals(vo.getStatus())) {
                anyWarn = true;
            }
        }
        overview.setInstances(rows);
        overview.setDependencies(aggregateDependencies(all));
        overview.setTotal(rows.size());
        overview.setOnline(online);
        overview.setOffline(rows.size() - online);
        overview.setVersions(versions);
        if (rows.isEmpty()) {
            overview.setWorstStatus("UNKNOWN");
        } else if (anyDown || online == 0) {
            // 有硬故障、或一台在线的都没有，都算整体不可用。
            overview.setWorstStatus("DOWN");
        } else if (anyWarn || overview.getOffline() > 0) {
            // 有实例掉线也是整体降级：容量少了，不能因为幸存实例都健康就报「正常」。
            overview.setWorstStatus("WARN");
        } else {
            overview.setWorstStatus("OK");
        }
        return overview;
    }

    /** 依赖类型的展示顺序：先数据存储，再实时通道，最后认证服务。 */
    private static final List<String> KIND_ORDER = List.of("MYSQL", "REDIS", "CENTRIFUGO", "OIDC");

    /**
     * 把各实例快照里的依赖项合并成一份「平台依赖视图」。
     *
     * <p>同一个 MySQL 节点被 3 台实例各测一次，页面只该出现一行，并说明「3/3 台可达」；
     * 状态取最差，说明取最差那条，延迟也取那条，保证点开看到的就是问题现场。
     */
    private List<DependencyVO> aggregateDependencies(List<InstanceStatus> rows) {
        Map<String, DependencyVO> merged = new LinkedHashMap<>();
        for (InstanceStatus row : rows) {
            SystemStatusVO snapshot = parseSnapshot(row);
            if (snapshot == null || snapshot.getDependencies() == null) {
                continue;
            }
            for (SystemStatusVO.Dependency dep : snapshot.getDependencies()) {
                if (dep == null || dep.getKind() == null) {
                    continue;
                }
                String key = dep.getKind() + "|" + (dep.getAddress() == null ? "" : dep.getAddress())
                        + "|" + (dep.getName() == null ? "" : dep.getName());
                DependencyVO vo = merged.get(key);
                if (vo == null) {
                    vo = new DependencyVO();
                    vo.setKind(dep.getKind());
                    vo.setName(dep.getName() == null ? dep.getKind() : dep.getName());
                    vo.setAddress(dep.getAddress() == null ? "" : dep.getAddress());
                    vo.setStatus(dep.getStatus());
                    vo.setDetail(dep.getDetail());
                    vo.setLatencyMs(dep.getLatencyMs());
                    merged.put(key, vo);
                } else if (statusRank(dep.getStatus()) > statusRank(vo.getStatus())) {
                    vo.setStatus(dep.getStatus());
                    vo.setDetail(dep.getDetail());
                    vo.setLatencyMs(dep.getLatencyMs());
                }
                vo.setInstances(vo.getInstances() + 1);
                DependencyProbeVO probe = new DependencyProbeVO();
                probe.setInstanceId(row.getInstanceId());
                probe.setServiceName(row.getServiceName());
                probe.setStatus(dep.getStatus());
                probe.setDetail(dep.getDetail());
                probe.setLatencyMs(dep.getLatencyMs());
                vo.getProbes().add(probe);
                if ("OK".equals(dep.getStatus())) {
                    vo.setOkInstances(vo.getOkInstances() + 1);
                } else if ("WARN".equals(dep.getStatus())) {
                    vo.setWarnInstances(vo.getWarnInstances() + 1);
                } else if ("DOWN".equals(dep.getStatus())) {
                    vo.setDownInstances(vo.getDownInstances() + 1);
                }
            }
        }
        List<DependencyVO> list = new ArrayList<>(merged.values());
        list.sort((a, b) -> {
            int ka = KIND_ORDER.indexOf(a.getKind());
            int kb = KIND_ORDER.indexOf(b.getKind());
            if (ka != kb) {
                return Integer.compare(ka < 0 ? KIND_ORDER.size() : ka, kb < 0 ? KIND_ORDER.size() : kb);
            }
            return String.valueOf(a.getAddress()).compareTo(String.valueOf(b.getAddress()));
        });
        return list;
    }

    /** SKIP（可选依赖未启用）与 OK 同级，不参与「最差」竞争。 */
    private static int statusRank(String status) {
        if ("DOWN".equals(status)) {
            return 2;
        }
        if ("WARN".equals(status)) {
            return 1;
        }
        return 0;
    }

    /**
     * 单个实例的体检明细：优先用它的心跳快照（能看已离线实例的最后一帧），
     * 查不到再退回本机实时快照。
     */
    public SystemStatusVO detail(String targetInstanceId) {
        if (!StringUtils.hasText(targetInstanceId) || instanceId.equals(targetInstanceId)) {
            return localSnapshot();
        }
        try {
            List<InstanceStatus> all = mapper.selectAllOrderByHeartbeat();
            for (InstanceStatus row : all) {
                if (targetInstanceId.equals(row.getInstanceId())) {
                    return parseSnapshot(row);
                }
            }
        } catch (Exception e) {
            log.warn("[Instance] 读取实例明细失败 instance={} err={}", targetInstanceId, e.getMessage());
        }
        return localSnapshot();
    }

    private InstanceStatusVO toVO(InstanceStatus row) {
        InstanceStatusVO vo = new InstanceStatusVO();
        vo.setInstanceId(row.getInstanceId());
        vo.setServiceName(row.getServiceName());
        vo.setHostname(row.getHostname());
        vo.setIp(row.getIp());
        vo.setPort(row.getPort());
        vo.setVersion(row.getVersion());
        vo.setStartTime(row.getStartTime());
        vo.setHeartbeatTime(row.getHeartbeatTime());

        long age = row.getHeartbeatTime() == null ? Long.MAX_VALUE
                : Duration.between(row.getHeartbeatTime(), LocalDateTime.now()).getSeconds();
        vo.setHeartbeatAgeSeconds(Math.max(0, age));
        boolean online = age <= OFFLINE_AFTER.getSeconds();
        vo.setOnline(online);

        SystemStatusVO snapshot = parseSnapshot(row);
        if (snapshot != null) {
            vo.setHeapUsedMb(snapshot.getHeapUsedMb());
            vo.setHeapMaxMb(snapshot.getHeapMaxMb());
            vo.setUptimeSeconds(snapshot.getUptimeSeconds());
            vo.setDiskFreeMb(snapshot.getDiskFreeMb());
            vo.setDiskTotalMb(snapshot.getDiskTotalMb());
            vo.setDbLatencyMs(snapshot.getDbLatencyMs());
        }
        String worst = online ? worstStatus(snapshot) : "OFFLINE";
        vo.setStatus(worst);
        SystemStatusVO.Check check = worstCheck(snapshot);
        if (check != null) {
            vo.setWorstCheckName(check.getName());
            vo.setWorstCheckDetail(check.getDetail());
        }
        return vo;
    }

    private SystemStatusVO parseSnapshot(InstanceStatus row) {
        if (!StringUtils.hasText(row.getSnapshotJson())) {
            return null;
        }
        try {
            return objectMapper.readValue(row.getSnapshotJson(), SystemStatusVO.class);
        } catch (Exception e) {
            log.debug("[Instance] 快照解析失败 instance={} err={}", row.getInstanceId(), e.getMessage());
            return null;
        }
    }

    /** DOWN > WARN > OK；SKIP 表示可选依赖未启用，不参与结论。 */
    static String worstStatus(SystemStatusVO snapshot) {
        if (snapshot == null || snapshot.getChecks() == null) {
            return "UNKNOWN";
        }
        boolean warn = false;
        for (SystemStatusVO.Check check : snapshot.getChecks()) {
            String s = check.getStatus();
            if ("DOWN".equals(s)) {
                return "DOWN";
            }
            if ("WARN".equals(s)) {
                warn = true;
            }
        }
        return warn ? "WARN" : "OK";
    }

    /** 找出最差的一项，列表里直接显示「数据库 DOWN」这种一眼能懂的信息。 */
    static SystemStatusVO.Check worstCheck(SystemStatusVO snapshot) {
        if (snapshot == null || snapshot.getChecks() == null) {
            return null;
        }
        SystemStatusVO.Check warn = null;
        for (SystemStatusVO.Check check : snapshot.getChecks()) {
            if ("DOWN".equals(check.getStatus())) {
                return check;
            }
            if ("WARN".equals(check.getStatus()) && warn == null) {
                warn = check;
            }
        }
        return warn;
    }
}
