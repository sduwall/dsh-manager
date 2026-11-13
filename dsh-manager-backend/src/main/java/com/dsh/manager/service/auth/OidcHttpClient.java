package com.dsh.manager.service.auth;

import com.dsh.manager.config.OidcResourceProperties;
import com.dsh.manager.exception.AuthException;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 只用于拉取 OIDC 标准元数据（discovery / JWKS）的极简 HTTP 客户端。
 *
 * <p>业务请求永远不调用它：JWKS 有本地缓存 + RS256 本地验签，IdP 短暂不可用不影响已签发令牌。
 * 使用 JDK 内置 HttpClient，零新增依赖；禁用自动重定向，避免 issuer 被诱导到不可信主机。
 */
@Component
public class OidcHttpClient {

    private static final int MAX_BODY = 256 * 1024;

    private final HttpClient client;

    public OidcHttpClient(OidcResourceProperties properties) {
        long timeout = Math.max(1, properties.getHttpTimeoutSeconds());
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(timeout))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.timeout = Duration.ofSeconds(timeout);
    }

    private final Duration timeout;

    public String getJson(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(timeout)
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<byte[]> response = client.send(request,
                    HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new AuthException("OIDC 元数据端点返回 HTTP " + response.statusCode());
            }
            byte[] body = response.body();
            if (body.length > MAX_BODY) {
                throw new AuthException("OIDC 元数据响应过大");
            }
            return new String(body, StandardCharsets.UTF_8);
        } catch (AuthException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AuthException("读取 OIDC 元数据被中断");
        } catch (Exception e) {
            throw new AuthException("无法连接 OIDC 身份提供方：" + e.getMessage());
        }
    }
}
