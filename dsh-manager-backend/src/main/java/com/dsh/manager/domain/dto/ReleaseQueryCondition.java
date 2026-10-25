package com.dsh.manager.domain.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 版本列表查询条件。
 *
 * <p>默认只返回已发布（PUBLISHED）版本——面向客户端/前端展示；
 * 管理端传 {@code includeDraft=true} 可查看草稿与已下线版本。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ReleaseQueryCondition extends PageQuery {

    /** 关键词（版本号 / 标题模糊匹配） */
    private String keyword;

    /** 状态筛选（DRAFT / PUBLISHED / OFFLINE） */
    private String status;

    /** 是否包含草稿与已下线版本，默认 false */
    private Boolean includeDraft;

    /** 发布时间起（yyyy-MM-dd HH:mm:ss 或 yyyy-MM-dd） */
    private String startTime;

    /** 发布时间止（yyyy-MM-dd HH:mm:ss 或 yyyy-MM-dd） */
    private String endTime;

    /** 是否包含草稿/下线版本。 */
    public boolean includeDraft() {
        return includeDraft != null && includeDraft;
    }
}
