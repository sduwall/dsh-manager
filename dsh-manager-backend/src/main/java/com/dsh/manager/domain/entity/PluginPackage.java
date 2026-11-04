package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 插件包本地存储元数据（对应 {@code tbl_plugin_package}）。
 *
 * <p>一个 catalog 条目（cap_code）可有多个版本；唯一键 (cap_code, version)。
 * 实际文件落在 {@link #storagePath}（由 storage-path + cap_code + version + 文件名 组成）。
 * {@link #sourceType} 标记来源：upload（管理端上传）/ mirror（从配置源 registry 拉取缓存）。
 */
@Data
@TableName("tbl_plugin_package")
public class PluginPackage {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 能力唯一码，与 tbl_plugin_catalog.cap_code 对应。 */
    @TableField("cap_code")
    private String capCode;

    /** 包版本。 */
    @TableField("version")
    private String version;

    /** 落盘文件名（如 xxx-0.1.0.tgz）。 */
    @TableField("file_name")
    private String fileName;

    /** 落盘绝对/相对路径。 */
    @TableField("storage_path")
    private String storagePath;

    /** 字节大小。 */
    @TableField("size_bytes")
    private Long sizeBytes;

    /** SHA-256 校验和。 */
    @TableField("checksum")
    private String checksum;

    /** 来源：upload / mirror。 */
    @TableField("source_type")
    private String sourceType;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
