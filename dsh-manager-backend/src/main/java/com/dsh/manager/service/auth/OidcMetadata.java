package com.dsh.manager.service.auth;

import com.dsh.manager.config.OidcResourceProperties;
import com.dsh.manager.exception.AuthException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * OIDC Discovery 元数据缓存：只认 {@code <issuer>/.well-known/openid-configuration}。
 *
 * <p>这是「开源后可替换」的关键——业务侧不知道 IdP 的具体实现，jwks_uri 从标准发现文档取；
 * 换成 Keycloak/dex 时只改 {@code security.auth.oidc.issuer}。若显式配置了 jwks-uri，
 * 也仍然校验 discovery 的 issuer 与配置一致，防止配错 issuer 导致误信任别的签发方。
 */
@Slf4j
@Component
public class OidcMetadata {

    private final OidcResourceProperties properties;
    private final OidcHttpClient http;
    private final ObjectMapper mapper;

    private volatile String cachedJwksUri;
    private volatile long cachedAt;

    public OidcMetadata(OidcResourceProperties properties, OidcHttpClient http, ObjectMapper mapper) {
        this.properties = properties;
        this.http = http;
        this.mapper = mapper;
    }

    public String issuer() {
        return trimSlash(properties.getIssuer());
    }

    /** 返回可用的 JWKS 地址；结果按 metadata-cache-seconds 缓存，失败时不缓存（下次重试）。 */
    public String jwksUri() {
        String configured = properties.getJwksUri();
        if (configured != null && !configured.isBlank()) {
            return configured.trim();
        }
        long ttl = Math.max(1, properties.getMetadataCacheSeconds()) * 1000L;
        String cached = cachedJwksUri;
        if (cached != null && System.currentTimeMillis() - cachedAt < ttl) {
            return cached;
        }
        synchronized (this) {
            cached = cachedJwksUri;
            if (cached != null && System.currentTimeMillis() - cachedAt < ttl) {
                return cached;
            }
            String url = issuer() + "/.well-known/openid-configuration";
            try {
                JsonNode document = mapper.readTree(http.getJson(url));
                String discoveredIssuer = document.path("issuer").asText("");
                if (!issuer().equals(trimSlash(discoveredIssuer))) {
                    throw new AuthException("OIDC issuer 不匹配：配置为 " + issuer()
                            + "，发现文档为 " + discoveredIssuer);
                }
                String jwks = document.path("jwks_uri").asText("");
                if (jwks.isBlank()) {
                    throw new AuthException("OIDC 发现文档缺少 jwks_uri");
                }
                cachedJwksUri = jwks;
                cachedAt = System.currentTimeMillis();
                log.info("[Oidc] discovery 已加载 issuer={} jwks_uri={}", issuer(), jwks);
                return jwks;
            } catch (AuthException e) {
                throw e;
            } catch (Exception e) {
                throw new AuthException("解析 OIDC 发现文档失败：" + e.getMessage());
            }
        }
    }

    private static String trimSlash(String value) {
        if (value == null) {
            return "";
        }
        String v = value.trim();
        return v.endsWith("/") ? v.substring(0, v.length() - 1) : v;
    }
}
