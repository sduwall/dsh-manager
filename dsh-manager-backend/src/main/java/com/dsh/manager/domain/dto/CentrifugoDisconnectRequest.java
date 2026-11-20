package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 运维面板断开连接的请求。user 必填、client 用于精确限定到单条连接。
 */
@Data
public class CentrifugoDisconnectRequest {

    @NotBlank(message = "user 不能为空")
    private String user;

    @NotBlank(message = "client 不能为空")
    private String client;
}
