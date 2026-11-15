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
}
