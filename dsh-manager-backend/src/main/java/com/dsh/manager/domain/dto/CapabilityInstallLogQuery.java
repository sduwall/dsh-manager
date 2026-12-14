package com.dsh.manager.domain.dto;

import com.dsh.manager.exception.ParamValidateException;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 安装记录列表查询（能力分析 → 安装记录）。
 *
 * <p>继承 {@link CapabilityFilter} 复用时间窗口 / 租户 / 环境口径：
 * {@code rangeDays} 与 {@code startTime~endTime} 二选一，由 Service 的 resolveRange 解析。
 *
 * <p>与明细页的区别：这里的 {@code type} 允许为空，空 = 插件 + 技能合并展示
 * （安装记录是流水，用户通常想按时间看「这台机器刚才装了什么」，不先选类型）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CapabilityInstallLogQuery extends CapabilityFilter {

    /** 关键字：能力编码 / 名称 / 包名 / 仓库地址 / 客户端 / 用户名 模糊匹配 */
    private String keyword;

    /** 操作类型：1 安装 / 0 卸载；不传 = 两者都要 */
    private Integer action;

    private Integer page;
    private Integer size;

    /** 校验并规范化分页参数；超上限/非法抛 40001。 */
    public void validate() {
        if (page != null && page < 1) {
            throw new ParamValidateException("page 必须 ≥ 1");
        }
        if (size != null && (size < 1 || size > 100)) {
            throw new ParamValidateException("size 必须在 1~100 之间");
        }
    }

    public int page() {
        return page == null || page < 1 ? 1 : page;
    }

    public int size() {
        return size == null || size < 1 ? 20 : size;
    }
}