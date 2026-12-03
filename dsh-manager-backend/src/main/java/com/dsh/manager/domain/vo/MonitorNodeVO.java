package com.dsh.manager.domain.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 依赖节点（管理端列表用，字段与表一一对应）。 */
@Data
public class MonitorNodeVO {

    private Long id;

    /** MYSQL / REDIS。 */
    private String nodeType;

    private String host;

    private Integer port;

    private String label;

    private Integer enabled;

    private Integer sortOrder;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    /** 展示用地址：host:port。 */
    public String getAddress() {
        return host + ":" + port;
    }
}
