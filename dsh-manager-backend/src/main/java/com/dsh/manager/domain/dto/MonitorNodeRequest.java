package com.dsh.manager.domain.dto;

import lombok.Data;

/** 依赖节点的新增/修改请求。 */
@Data
public class MonitorNodeRequest {

    /** MYSQL / REDIS，缺省 MYSQL。 */
    private String nodeType;

    private String host;

    private Integer port;

    private String label;

    /** 1 启用 / 0 停用，缺省启用。 */
    private Integer enabled;

    private Integer sortOrder;
}
