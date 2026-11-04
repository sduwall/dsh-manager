package com.dsh.manager.domain.vo;

import com.dsh.manager.domain.entity.PluginPackage;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管控端「历史版本」列表项（来自 tbl_plugin_package）。
 *
 * <p>分发模型 A：一个能力码在市场目录（tbl_plugin_catalog）里只有一行「当前上架版本」，
 * 但本地存储可以有多个版本；旧版本仍可下载，也可一键切回成为上架版本。
 * {@link #active} 标记该版本是否是目录当前指向的版本。
 */
@Data
public class PluginVersionVO {

    private Long id;
    private String capCode;
    private String version;
    private String fileName;
    private Long sizeBytes;
    private String checksum;
    /** upload（管理端上传）/ mirror（从配置源拉取缓存）。 */
    private String sourceType;
    /** 是否为当前市场目录指向的上架版本。 */
    private Boolean active;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;

    public static PluginVersionVO from(PluginPackage p, boolean active) {
        PluginVersionVO v = new PluginVersionVO();
        v.setId(p.getId());
        v.setCapCode(p.getCapCode());
        v.setVersion(p.getVersion());
        v.setFileName(p.getFileName());
        v.setSizeBytes(p.getSizeBytes());
        v.setChecksum(p.getChecksum());
        v.setSourceType(p.getSourceType());
        v.setActive(active);
        v.setCreateTime(p.getCreateTime());
        v.setUpdateTime(p.getUpdateTime());
        return v;
    }
}
