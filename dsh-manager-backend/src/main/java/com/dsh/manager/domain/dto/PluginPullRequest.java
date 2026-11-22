package com.dsh.manager.domain.dto;

import lombok.Data;

/**
 * 一键拉取 / 缺包自动回源 请求：从配置的 registry 基址取 npm tarball。
 *
 * <p>tarball URL = {@code {sourceBaseUrl}/{pkg}/-/{pkg}-{version}.tgz}（scope 的 {@code /} 编码为 %2f）；
 * 若提供 {@link #sourceUrl} 则直接用它，忽略 pkg 拼接。
 */
@Data
public class PluginPullRequest {

    /** 能力码（同时作为落库 cap_code）。 */
    private String capCode;

    /** 能力类型：PLUGIN / SKILL / RECIPE，默认 PLUGIN。 */
    private String capType;

    /** 工作台引用标识（PLUGIN=cordis entry id，SKILL=技能目录名）。 */
    private String entryId;

    /** 版本。 */
    private String version;

    /** npm 包名；为空时取 capCode。scoped 包形如 @scope/name。 */
    private String pkg;

    /** 显式 tarball URL，优先于 pkg 拼接（用于非标准源）。 */
    private String sourceUrl;
}
