package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 版本修正工单出参（管控端审核列表 / 客户端查询处理结果共用）。 */
@Data
public class CompatFixVO {

    private Long id;

    /** PENDING / APPROVED / APPLIED / APPLY_FAILED / REJECTED / WITHDRAWN / EXPIRED。 */
    private String status;

    /** 状态中文名，便于前端直接展示。 */
    private String statusLabel;

    private String targetType;
    private String targetCode;
    private String profileCode;
    private String clientId;
    private String clientUser;
    private String runtimeVersion;

    private List<Item> issues = new ArrayList<>();
    private Proposal proposal;
    private String appliedSummary;
    private Integer reportCount;

    /** 受影响设备数（多客户端同一问题自动合并后累加）。 */
    private Integer affectedClients;

    /** 各设备上报明细；仅详情接口返回。 */
    private List<Reporter> reporters;

    private String reviewerSub;
    private String reviewerName;
    private String reviewComment;
    private LocalDateTime reviewTime;
    private LocalDateTime applyTime;
    private LocalDateTime expireTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    /** 状态流转轨迹（只对管控端返回，客户端只看当前状态）。 */
    private List<Event> events;

    @Data
    public static class Item {
        private String spec;
        private String requiredRange;
        private String targetRange;
        private String errorMessage;
    }

    @Data
    public static class Proposal {
        private List<Patch> assetPatches = new ArrayList<>();
        private String targetRange;
        private String note;
    }

    @Data
    public static class Patch {
        private String fromSpec;
        private String toSpec;
    }

    @Data
    public static class Event {
        private String fromStatus;
        private String toStatus;
        private String actorType;
        private String actorName;
        private String comment;
        private LocalDateTime createTime;
    }

    /** 单台设备的上报情况（同一工单可有多条）。 */
    @Data
    public static class Reporter {
        private String clientId;
        private String clientUser;
        private String profileCode;
        private Integer reportCount;
        private LocalDateTime firstReportTime;
        private LocalDateTime lastReportTime;
        private String lastError;
    }
}
