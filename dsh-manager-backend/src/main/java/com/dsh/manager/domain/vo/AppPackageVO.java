package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 客户端安装包展示对象（同时作为客户端更新检查的元数据契约）。
 *
 * <p>{@code downloadPath} 是相对路径，客户端拼上自己的云端 base_url 再下载，
 * 避免服务端下发绝对地址被改成第三方站点（SSRF / 供应链风险）。
 */
@Data
public class AppPackageVO {

    private Long id;
    private String version;
    private String os;
    private String arch;
    private String fileName;
    private Long fileSize;
    private String sha256;
    private String status;
    private String notes;
    private Boolean mandatory;
    private String downloadPath;
    /** 上传人的 OIDC sub。 */
    private String createBy;
    /** 上传人的显示名。 */
    private String createByName;
    /** 最后操作人的 sub / 显示名。 */
    private String updateBy;
    private String updateByName;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;
}
