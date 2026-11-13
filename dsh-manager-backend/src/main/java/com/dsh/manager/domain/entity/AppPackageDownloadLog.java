package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户端安装包下载记录（对应 {@code tbl_app_package_download_log}）。
 *
 * <p>用户身份只存 OIDC 标准 {@code sub} 与展示名，不引用 IdP 私有用户表，
 * 因此换成 Keycloak / dex 等任意兼容实现后历史记录仍可对账。
 * 版本/平台/文件名都是「下载当时」的快照，包被覆盖或删除后记录依旧有效。
 */
@Data
@TableName("tbl_app_package_download_log")
public class AppPackageDownloadLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 客户端提供的幂等键（重试/断点续传去重），直连下载为 null。 */
    @TableField("message_id")
    private String messageId;

    @TableField("package_id")
    private Long packageId;

    @TableField("dsh_version")
    private String version;

    @TableField("os")
    private String os;

    @TableField("arch")
    private String arch;

    @TableField("file_name")
    private String fileName;

    /** OIDC access_token 的 sub（稳定标识）。 */
    @TableField("user_sub")
    private String userSub;

    /** OIDC name / preferred_username。 */
    @TableField("user_name")
    private String userName;

    /** 发起下载的 OIDC 客户端（SPA / 桌面端）。 */
    @TableField("client_id")
    private String clientId;

    @TableField("client_ip")
    private String clientIp;

    @TableField("user_agent")
    private String userAgent;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    @TableField("download_time")
    private LocalDateTime downloadTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    @TableField("create_time")
    private LocalDateTime createTime;
}
