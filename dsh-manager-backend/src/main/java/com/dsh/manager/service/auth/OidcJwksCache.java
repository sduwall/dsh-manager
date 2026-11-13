package com.dsh.manager.service.auth;

import com.dsh.manager.exception.AuthException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

/**
 * JWKS 公钥缓存（按 kid）。
 *
 * <p>业务请求只做内存查表 + 本地 RS256 验签，亚毫秒级，无远程调用。命中未知 kid
 * （IdP 轮换密钥）时强制刷新一次；缓存 10 分钟；同一时刻只允许一个线程刷新。
 */
@Slf4j
@Component
public class OidcJwksCache {

    private static final long TTL_MS = 10 * 60 * 1000L;

    private final OidcMetadata metadata;
    private final OidcHttpClient http;
    private final ObjectMapper mapper;

    private volatile Map<String, PublicKey> keys = Map.of();
    private volatile long loadedAt;

    public OidcJwksCache(OidcMetadata metadata, OidcHttpClient http, ObjectMapper mapper) {
        this.metadata = metadata;
        this.http = http;
        this.mapper = mapper;
    }

    public PublicKey publicKey(String kid) {
        if (kid == null || kid.isBlank()) {
            throw new AuthException("access_token 缺少 kid");
        }
        PublicKey key = keys.get(kid);
        long now = System.currentTimeMillis();
        if (key != null && now - loadedAt < TTL_MS) {
            return key;
        }
        synchronized (this) {
            key = keys.get(kid);
            if (key != null && System.currentTimeMillis() - loadedAt < TTL_MS) {
                return key;
            }
            refresh();
            key = keys.get(kid);
            if (key == null) {
                throw new AuthException("JWKS 中找不到签名密钥 kid=" + kid);
            }
            return key;
        }
    }

    /** 主动使缓存失效（密钥轮换或运维强制刷新时调用）。 */
    public void invalidate() {
        loadedAt = 0;
    }

    private void refresh() {
        try {
            JsonNode root = mapper.readTree(http.getJson(metadata.jwksUri()));
            JsonNode array = root.path("keys");
            if (!array.isArray()) {
                throw new AuthException("JWKS 响应缺少 keys 数组");
            }
            Map<String, PublicKey> loaded = new HashMap<>();
            KeyFactory factory = KeyFactory.getInstance("RSA");
            for (JsonNode item : array) {
                String kid = item.path("kid").asText("");
                String kty = item.path("kty").asText("");
                String alg = item.path("alg").asText("RS256");
                String n = item.path("n").asText("");
                String e = item.path("e").asText("");
                if (kid.isBlank() || !"RSA".equals(kty) || !"RS256".equals(alg)
                        || n.isEmpty() || e.isEmpty()) {
                    continue;
                }
                BigInteger modulus = new BigInteger(1, Base64.getUrlDecoder().decode(n));
                BigInteger exponent = new BigInteger(1, Base64.getUrlDecoder().decode(e));
                loaded.put(kid, factory.generatePublic(new RSAPublicKeySpec(modulus, exponent)));
            }
            if (loaded.isEmpty()) {
                throw new AuthException("JWKS 中没有可用的 RS256 公钥");
            }
            keys = loaded;
            loadedAt = System.currentTimeMillis();
            log.info("[Oidc] JWKS 已刷新，可用 kid 数={}", loaded.size());
        } catch (AuthException e) {
            throw e;
        } catch (Exception e) {
            throw new AuthException("解析 JWKS 失败：" + e.getMessage());
        }
    }
}
