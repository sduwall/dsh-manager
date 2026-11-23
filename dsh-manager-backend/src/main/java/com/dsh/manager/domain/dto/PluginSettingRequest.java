package com.dsh.manager.domain.dto;

import lombok.Data;

/**
 * 保存插件/技能分发设置请求（管理端「源地址 / 存储路径」配置）。仅覆盖非空字段。
 */
@Data
public class PluginSettingRequest {

    /** 插件与技能共用的源 registry 基址，默认 https://registry.npmjs.org。 */
    private String sourceBaseUrl;

    /** 插件与技能共用的本地存储根目录，默认 ./data/plugins，内部按 capType 分层。 */
    private String storagePath;
}
