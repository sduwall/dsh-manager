package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 全局 API 限流规则实体（对应 {@code tbl_api_rate_limit}）。
 *
 * <p>规则为「限流配置」的唯一真实源；命中内网保留字的字段统一加 {@code dsh_} 前缀，
 * 实体字段名保持驼峰不变（由 {@link TableField} 映射真实列名）。
 *
 * <p>默认无任何规则 = 全局不限流；仅当请求路径命中 {@code enabled=1} 的规则时才限流。
 */
@Data
@TableName("tbl_api_rate_limit")
public class ApiRateLimitRule {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 规则名称（如 反馈提交限流） */
    @TableField("dsh_name")
    private String name;

    /** Ant 风格路径匹配（如 /api/v1/client/feedback/submit 或 /api/v1/client/**） */
    @TableField("dsh_path_pattern")
    private String pathPattern;

    /** 限流维度：IP / TOKEN / CLIENT / GLOBAL（见 {@link com.dsh.manager.domain.enums.RateLimitScope}） */
    @TableField("dsh_scope")
    private String scope;

    /** 窗口内允许的最大请求数 */
    @TableField("dsh_limit_count")
    private Integer limitCount;

    /** 限流窗口（秒） */
    @TableField("dsh_window_seconds")
    private Integer windowSeconds;

    /** 是否启用：1=启用, 0=停用 */
    @TableField("dsh_enabled")
    private Integer enabled;

    private String createBy;
    private String updateBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    /** 是否启用（Boolean 视图；改名避免与 getEnabled() 形成 MyBatis 反射的 ambiguous getter）。 */
    public boolean isRuleEnabled() {
        return enabled != null && enabled == 1;
    }
}
