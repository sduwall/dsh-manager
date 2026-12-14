package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户端本地安装的插件/技能（对应 {@code tbl_local_capability}）。
 *
 * <p>与市场目录（{@code tbl_plugin_catalog} / {@code tbl_skill_catalog}）刻意分表：
 * 本地能力没有「上架/下架」概念，归属是**上传者本人**，默认私有；只有管理员配置
 * 共享后才会出现在别人的「共享给我」列表里。同一上传者 + 类型 + 名字唯一，
 * 这是「一个维度内不重复」的服务端兜底。
 */
@Data
@TableName("tbl_local_capability")
public class LocalCapability {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 对外标识（UUID）：客户端下载、管理员配置共享都用它，不暴露自增 id。 */
    @TableField("cap_uid")
    private String capUid;

    /** 上传者 OIDC sub（稳定标识，改名不变）。 */
    @TableField("owner_sub")
    private String ownerSub;

    @TableField("owner_name")
    private String ownerName;

    /** 上传来源客户端标识（MAC 优先），用于「哪台机器传的」追溯。 */
    @TableField("owner_client_id")
    private String ownerClientId;

    /** PLUGIN / SKILL。 */
    @TableField("cap_type")
    private String capType;

    /** 包名（插件取 package.json name）或技能名（SKILL.md frontmatter name），去重键。 */
    @TableField("cap_name")
    private String capName;

    @TableField("cap_version")
    private String capVersion;

    @TableField("description")
    private String description;

    @TableField("file_name")
    private String fileName;

    @TableField("storage_path")
    private String storagePath;

    @TableField("size_bytes")
    private Long sizeBytes;

    /** SHA-256：客户端下载后可校验，避免半包安装。 */
    @TableField("checksum")
    private String checksum;

    /** PRIVATE=仅上传者；SHARED=存在共享目标。 */
    @TableField("share_scope")
    private String shareScope;

    @TableField("create_time")
    private LocalDateTime createTime;

    @TableField("update_time")
    private LocalDateTime updateTime;
}
