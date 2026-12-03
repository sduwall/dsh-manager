package com.dsh.manager.domain.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 角色列表查询条件（仅 role:list 权限可用）。
 *
 * <p>keyword 对角色编码与角色名称做模糊匹配；角色表规模在几十行量级，
 * 这里不再像用户表那样限制为前缀匹配。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class RoleQueryCondition extends PageQuery {

    /** 角色编码 / 名称关键词，空串表示不过滤 */
    private String keyword;

    /** 是否内置角色，null 表示不过滤 */
    private Boolean builtin;

    public String normalizedKeyword() {
        return keyword == null ? "" : keyword.trim();
    }

    /** -1 表示不过滤，避免 SQL 里出现 nullable 参数导致的 jdbcType 问题。 */
    public int builtinFilter() {
        return builtin == null ? -1 : (builtin ? 1 : 0);
    }
}
