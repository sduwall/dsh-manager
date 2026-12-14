package com.dsh.manager.domain.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户列表查询条件（仅 user:list 权限可用）。
 *
 * <p>keyword 按登录名<b>前缀</b>匹配，命中 uk_oidc_username 索引，避免 %xxx% 全表扫描。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class UserQueryCondition extends PageQuery {

    /** 登录名前缀，空串表示不过滤 */
    private String keyword;

    /** 按角色过滤，空串表示不过滤 */
    private String roleCode;

    /** 按启停状态过滤，null 表示不过滤 */
    private Boolean enabled;

    /**
     * 按角色授权有效期过滤。
     *
     * <p>未选具体角色时使用用户级互斥三态：
     * {@code active_all}=全部有效（无过期行）、{@code partial}=部分过期（有效与过期并存）、
     * {@code expired_all}=全部过期（至少一条过期且无有效行）；{@code all}=不过滤（默认）。
     *
     * <p>选定具体角色时退化为角色级：{@code active}=该角色有效、{@code expired}=该角色已过期。
     */
    private String grantStatus;

    public String normalizedKeyword() {
        return keyword == null ? "" : keyword.trim();
    }

    public String normalizedRoleCode() {
        return roleCode == null ? "" : roleCode.trim();
    }

    /** -1 表示不过滤，避免 SQL 里出现 nullable 参数导致的 jdbcType 问题。 */
    public int enabledFilter() {
        return enabled == null ? -1 : (enabled ? 1 : 0);
    }

    /** 非法/缺省值统一按 all 处理，避免脏参数让列表查不出数据。 */
    public String normalizedGrantStatus() {
        if (grantStatus == null) {
            return "all";
        }
        return switch (grantStatus.trim().toLowerCase()) {
            case "active", "expired", "active_all", "partial", "expired_all" ->
                    grantStatus.trim().toLowerCase();
            default -> "all";
        };
    }
}
