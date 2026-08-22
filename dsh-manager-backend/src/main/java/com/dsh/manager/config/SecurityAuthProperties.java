package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 鉴权配置（{@code security.auth.*}）。
 *
 * <p>鉴权方式固定为「共享 Token」：所有客户端共用一个静态 token（{@code security.auth.token}），
 * 通过请求头 {@code Authorization: Bearer <token>} 携带，token 保持不变。
 *
 * <p>{@code apiKey} 仅作为客户端上报信息字段落库审计，不参与鉴权（不在此配置）。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "security.auth")
public class SecurityAuthProperties {

    /** 共享鉴权 Token（固定静态值，所有客户端共用，请求头 {@code Authorization: Bearer <token>}） */
    private String token = "dsh-manager-token-2026";

    /** 管控台登录用户名（写死，用于前端登录换取共享 token） */
    private String username = "admin";

    /** 管控台登录密码（写死，生产务必修改） */
    private String password = "Admin2026";
}
