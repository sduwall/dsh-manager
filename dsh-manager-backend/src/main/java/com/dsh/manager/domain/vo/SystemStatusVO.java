package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 运行状态快照：给「系统管理 → 运行状态」页用，只读、无副作用。 */
@Data
public class SystemStatusVO {

    /**
     * 采集方身份。多实例部署时必须带上，否则页面无法说明这些数字来自哪台机器；
     * 从心跳行还原历史快照时这几个字段同样用于标注。
     */
    private String instanceId;
    private String serviceName;
    private String hostname;
    private Integer port;
    private String version;
    private LocalDateTime startTime;

    private LocalDateTime generatedAt;

    /** 进程运行时长（秒）。 */
    private long uptimeSeconds;

    /** 堆已用 / 堆上限（MB）。 */
    private long heapUsedMb;
    private long heapMaxMb;

    private int threadCount;

    /** 数据库连通性与单次探测耗时。 */
    private boolean dbOk;
    private long dbLatencyMs;
    private Integer dbPoolActive;
    private Integer dbPoolIdle;
    private Integer dbPoolMax;

    /** Redis：未配置时 configured=false，不视为故障。 */
    private boolean redisConfigured;
    private boolean redisOk;
    private long redisLatencyMs;

    /** Centrifugo：未配置时 configured=false。 */
    private boolean centrifugoConfigured;
    private boolean centrifugoOk;
    private long centrifugoLatencyMs;

    private long diskTotalMb;
    private long diskFreeMb;

    /** 审计异步队列积压条数。 */
    private int auditQueueBacklog;

    /** 近 24 小时审计失败条数（越权探测 / 业务报错都会落这里）。 */
    private long auditFail24h;

    /** 逐项体检结果，前端直接按顺序渲染。 */
    private List<Check> checks = new ArrayList<>();

    /**
     * 依赖服务清单（结构化）：MySQL / Redis 节点、Centrifugo、OIDC 认证服务。
     *
     * <p>与 {@link #checks} 的区别是「可归并」：多实例时同一个数据库节点会被每台实例各测一次，
     * 聚合页按 kind+address 合并成一行，显示「几台实例可达」，而不是刷出 N 行同名检查项。
     */
    private List<Dependency> dependencies = new ArrayList<>();

    @Data
    public static class Dependency {
        /** MYSQL / REDIS / CENTRIFUGO / OIDC。 */
        private String kind;
        /** 展示名，如「MySQL 节点 10.0.0.12:3306（只读副本）」。 */
        private String name;
        /** 连接地址：host:port 或 URL。 */
        private String address;
        /** OK / WARN / DOWN / SKIP。 */
        private String status;
        private String detail;
        private Long latencyMs;

        public Dependency() {
        }

        public Dependency(String kind, String name, String address, String status, String detail, Long latencyMs) {
            this.kind = kind;
            this.name = name;
            this.address = address;
            this.status = status;
            this.detail = detail;
            this.latencyMs = latencyMs;
        }
    }

    @Data
    public static class Check {
        private String name;
        /** OK / WARN / DOWN / SKIP。 */
        private String status;
        private String detail;
        private Long latencyMs;
        /**
         * 检查项归属：INSTANCE = 该实例自身（JVM / 磁盘 / 审计队列），
         * DEPENDENCY = 它连的外部依赖（MySQL / Redis / Centrifugo / OIDC / 库表登记的节点）。
         * 前端据此把"实例自身"和"依赖"分开展示，两处不再互相夹杂。
         * 旧快照缺该字段时按 INSTANCE 处理。
         */
        private String category;

        public Check() {
            this.category = "INSTANCE";
        }

        public Check(String name, String status, String detail, Long latencyMs) {
            this.category = "INSTANCE";
            this.name = name;
            this.status = status;
            this.detail = detail;
            this.latencyMs = latencyMs;
        }

        public Check(String name, String status, String detail, Long latencyMs, String category) {
            this.name = name;
            this.status = status;
            this.detail = detail;
            this.latencyMs = latencyMs;
            this.category = category;
        }
    }
}
