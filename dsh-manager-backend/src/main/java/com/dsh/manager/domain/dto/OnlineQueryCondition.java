package com.dsh.manager.domain.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 实时在线列表查询条件（分页 + 多维筛选）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class OnlineQueryCondition extends PageQuery {

    /** 客户端标识（精确） */
    private String clientId;

    /** 用户 ID（精确） */
    private String userId;

    /** 用户名（模糊） */
    private String userName;

    /** 部门（精确） */
    private String department;

    /** 租户 ID（精确） */
    private String tenantId;

    /** 客户端版本（精确） */
    private String clientVersion;

    /** 用户 IP（精确） */
    private String userIp;

    /** 状态筛选：ONLINE/CLOSED/TIMEOUT；不传查全部（历史会话列表） */
    private String status;
}
