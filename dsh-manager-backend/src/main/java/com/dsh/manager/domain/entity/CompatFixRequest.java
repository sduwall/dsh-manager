package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户端上报的「版本修正工单」（对应 {@code tbl_compat_fix_request}）。
 *
 * <p>背景：管控端配的工作台/配方版本不对时，客户端只有真正 install 才会被 dsh 拒绝
 * （{@code installation rejected: incompatible with dsh x.y.z}）。此时客户端上报本工单，
 * 管控端据此生成「建议改法」，但<b>必须管理员审核通过才会真正改数据</b>——
 * 客户端不能直接改管控端配置，避免任意一台机器的运行时版本把公共目录改坏。
 *
 * <p>状态机见 {@link com.dsh.manager.service.compat.CompatFixStatus}，每次流转都写
 * {@code tbl_compat_fix_event}，形成可审计的处理轨迹。
 */
@Data
@TableName("tbl_compat_fix_request")
public class CompatFixRequest {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 指纹：targetType + targetCode + 运行时版本 + 冲突明细的 SHA-256。
     * 唯一索引保证「同一台机器同一问题」只开一张工单，重复上报只累加次数。
     */
    private String fingerprint;

    /** PENDING / APPROVED / APPLIED / REJECTED / WITHDRAWN / EXPIRED / APPLY_FAILED。 */
    private String status;

    /** RECIPE / WORKSPACE。 */
    @TableField("target_type")
    private String targetType;

    /** 配方码或工作台码（不是 id：跨环境导入后 id 会变）。 */
    @TableField("target_code")
    private String targetCode;

    @TableField("profile_code")
    private String profileCode;

    @TableField("client_id")
    private String clientId;

    @TableField("client_user")
    private String clientUser;

    /** 客户端自报的 dsh 运行时版本，如 0.2.2-rc.5。 */
    @TableField("runtime_version")
    private String runtimeVersion;

    /** 冲突明细 JSON（[{spec, requiredRange, targetRange}]）。 */
    @TableField("detected_issues")
    private String detectedIssues;

    /** 建议改法 JSON（{assetPatches:[{fromSpec,toSpec}], targetRange}）。 */
    private String proposal;

    /** 生效后的变更摘要（给自己和后来人看的）。 */
    @TableField("applied_summary")
    private String appliedSummary;

    /** 同一指纹被上报的次数。 */
    @TableField("report_count")
    private Integer reportCount;

    /**
     * 受影响设备数（distinct clientId）。
     *
     * <p>多台客户端撞到同一问题时工单会合并成一张，管理员靠这个数字判断影响面；
     * 明细在 {@code tbl_compat_fix_reporter}，这里冗余一份让列表页不必聚合查询。
     */
    @TableField("affected_clients")
    private Integer affectedClients;

    @TableField("reviewer_sub")
    private String reviewerSub;

    @TableField("reviewer_name")
    private String reviewerName;

    @TableField("review_comment")
    private String reviewComment;

    @TableField("review_time")
    private LocalDateTime reviewTime;

    @TableField("apply_time")
    private LocalDateTime applyTime;

    /** 待审超时时间：过期自动 EXPIRED，避免旧工单被翻出来后误批。 */
    @TableField("expire_time")
    private LocalDateTime expireTime;

    @TableField("last_report_time")
    private LocalDateTime lastReportTime;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
