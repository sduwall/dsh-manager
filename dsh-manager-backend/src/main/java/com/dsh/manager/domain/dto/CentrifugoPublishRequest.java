package com.dsh.manager.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.Map;

/**
 * 运维面板手动发布消息的请求。data 为任意 JSON 对象，原样作为 publication.data。
 */
@Data
public class CentrifugoPublishRequest {

    @NotBlank(message = "频道不能为空")
    private String channel;

    @NotNull(message = "data 不能为空")
    private Map<String, Object> data;
}
