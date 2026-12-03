package com.dsh.manager.domain.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 权限点列表查询条件（仅 permission:list 权限可用）。
 *
 * <p>keyword 对权限编码与权限名称做模糊匹配；权限点总量固定为几十项。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PermissionQueryCondition extends PageQuery {

    /** 权限编码 / 名称关键词，空串表示不过滤 */
    private String keyword;

    public String normalizedKeyword() {
        return keyword == null ? "" : keyword.trim();
    }
}
