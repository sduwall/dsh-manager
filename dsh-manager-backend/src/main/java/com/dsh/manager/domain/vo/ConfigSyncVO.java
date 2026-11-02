package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 配置同步下载返回。与上传字段一一对应，仅暴露密文相关字段与更新时间。
 */
@Data
public class ConfigSyncVO {

    private String algorithm;
    private String nonce;
    private String cipherText;
    private String version;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updatedAt;
}
