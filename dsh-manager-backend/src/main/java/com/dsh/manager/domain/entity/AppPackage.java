package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户端安装包（对应 {@code tbl_app_package}）。
 *
 * <p>与插件包（{@code tbl_plugin_package}）完全隔离：插件是 npm tarball，
 * 由 pnpm 解包进 profile；这里是可执行安装程序（exe/msi/dmg/AppImage 等），
 * 由客户端下载校验后直接拉起，两个链路不共用任何安装逻辑。
 *
 * <p>os / arch 与 Rust {@code std::env::consts} 一致，arch 空串表示通用包。
 */
@Data
@TableName("tbl_app_package")
public class AppPackage {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("dsh_version")
    private String version;

    @TableField("os")
    private String os;

    @TableField("arch")
    private String arch;

    @TableField("file_name")
    private String fileName;

    @TableField("storage_path")
    private String storagePath;

    @TableField("file_size")
    private Long fileSize;

    @TableField("sha256")
    private String sha256;

    /** DRAFT / PUBLISHED / OFFLINE */
    @TableField("dsh_status")
    private String status;

    @TableField("notes")
    private String notes;

    @TableField("mandatory")
    private Integer mandatory;

    /** 上传人的 OIDC sub（稳定标识，不随改名变化）。 */
    @TableField("create_by")
    private String createBy;

    /** 上传人的显示名（access_token 的 name / preferred_username）。 */
    @TableField("create_by_name")
    private String createByName;

    @TableField("create_time")
    private LocalDateTime createTime;

    /** 最后一次覆盖上传 / 状态变更人的 sub。 */
    @TableField("update_by")
    private String updateBy;

    @TableField("update_by_name")
    private String updateByName;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
