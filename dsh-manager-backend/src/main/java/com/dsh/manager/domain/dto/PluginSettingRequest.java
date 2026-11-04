package com.dsh.manager.domain.dto;

import lombok.Data;

/**
 * 保存插件分发设置请求（管理端「源地址 / 存储路径」配置）。仅覆盖非空字段。
 */
@Data
public class PluginSettingRequest {

    /** 插件源 registry 基址，默认 https://registry.npmjs.org。 */
    private String sourceBaseUrl;

    /** 插件本地存储根目录，默认 ./data/plugins。 */
    private String storagePath;
}
