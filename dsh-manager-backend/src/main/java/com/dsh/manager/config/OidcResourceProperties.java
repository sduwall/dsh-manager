package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * OIDC 资源服务配置（{@code security.auth.oidc.*}）。
 *
 * <p>dsh-manager-backend 只作为标准 OAuth2/OIDC Resource Server：验签链路不读取 IdP 数据库、
 * 不调用任何私有接口，只依赖 {@code issuer} + discovery + {@code jwks_uri} 做本地 RS256 验签，
 * 并校验标准 claims（iss / aud / exp / nbf / sub）。替换成 Keycloak、dex 或任意兼容 IdP 时，
 * 只需改这里的两项配置，业务代码零改动。
 *
 * <p>注意区分：用户 / 角色 / 权限<code>管理接口</code>会读写同一个物理库中 IdP 拥有的
 * {@code tbl_oidc_*} 表（见 {@code service.user} 包），这是业务管理，不属于令牌验签；
 * 验签本身始终只依赖 JWT 内的 roles / permissions claim，不回查用户目录。
 *
 * <p>原先的「共享静态 Bearer + 写死登录账号密码」已整体删除，不再保留兼容分支。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "security.auth.oidc")
public class OidcResourceProperties {

    /** IdP 的 issuer，必须与 access_token 的 iss claim 完全一致（含 scheme/host/port，结尾无斜杠）。 */
    private String issuer = "http://127.0.0.1:9000";

    /** access_token 的 aud，与 IdP 的 access-token audience 配置一致。 */
    private String audience = "dsh-manager";

    /**
     * JWKS 地址。留空时从 {@code <issuer>/.well-known/openid-configuration} 的 jwks_uri 自动发现，
     * 这是默认且推荐的用法（换 IdP 只改 issuer 一处）。
     */
    private String jwksUri = "";

    /** discovery / JWKS 缓存时长（秒），业务请求不产生远程调用。 */
    private long metadataCacheSeconds = 3600L;

    /** 允许的时钟偏差（秒），用于 exp / nbf 判定。 */
    private long clockSkewSeconds = 60L;

    /** 拉取 discovery / JWKS 的连接与请求超时（秒）。 */
    private long httpTimeoutSeconds = 5L;
}
