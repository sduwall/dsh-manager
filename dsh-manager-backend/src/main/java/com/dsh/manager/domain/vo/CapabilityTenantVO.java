package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 租户下拉选项。
 *
 * <p>数据库没有独立的租户名表：capability 各事件日志表（tbl_plugin/skill_install/invoke_log）
 * 的租户列为 {@code tenant_id}，与 tbl_client_session_report.tenant_id 同名同义。
 * 故 {@code id} 与 {@code name} 均取该列的原值。
 */
@Data
public class CapabilityTenantVO {

    /** 租户ID（即 tenant_id 列原值） */
    private String id;

    /** 租户展示名（无独立名表，当前等于 tenant_id 原值） */
    private String name;
}
