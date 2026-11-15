package com.dsh.oidc.web;

import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.store.OidcRepository.AuthCode;
import com.dsh.oidc.store.OidcRepository.RefreshRecord;
import com.dsh.oidc.store.OidcRepository.SsoUser;
import com.dsh.oidc.support.JwtSigner;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Token 端点：authorization_code（含 PKCE 校验）与 refresh_token（轮换）。 */
@RestController
public class TokenController {

    private final OidcSupport support;
    private final OidcRepository repository;

    public TokenController(OidcSupport support, OidcRepository repository) {
        this.support = support;
        this.repository = repository;
    }

    @PostMapping(value = "/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Map<String, Object>> token(@RequestParam Map<String, String> form) throws Exception {
        String grantType = form.get("grant_type");
        Map<String, Object> body;
        if ("authorization_code".equals(grantType)) {
            body = authorizationCode(form);
        } else if ("refresh_token".equals(grantType)) {
            body = refreshToken(form);
        } else {
            throw new OidcException("unsupported_grant_type", "不支持的 grant_type", 400);
        }
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .header("Pragma", "no-cache")
                .body(body);
    }

    private Map<String, Object> authorizationCode(Map<String, String> form) throws Exception {
        String clientId = form.get("client_id");
        support.validateClient(clientId);
        String code = form.get("code");
        if (code == null || code.isBlank()) {
            throw OidcException.invalidGrant("缺少 code");
        }
        // consumeCode 内部为行锁 + 条件更新，保证授权码严格一次性
        AuthCode stored = repository.consumeCode(code)
                .orElseThrow(() -> OidcException.invalidGrant("code 无效、已使用或已过期"));
        if (!support.constantEquals(clientId, stored.clientId())) {
            throw OidcException.invalidGrant("client_id 不匹配");
        }
        if (!support.constantEquals(form.get("redirect_uri"), stored.redirectUri())) {
            throw OidcException.invalidGrant("redirect_uri 不匹配");
        }
        String verifier = form.get("code_verifier");
        if (verifier == null || verifier.isBlank()) {
            throw OidcException.invalidGrant("缺少 code_verifier");
        }
        if (!support.constantEquals(JwtSigner.pkceS256(verifier), stored.codeChallenge())) {
            throw OidcException.invalidGrant("PKCE 校验失败");
        }
        SsoUser user = repository.findUserBySub(stored.sub())
                .orElseThrow(() -> OidcException.invalidGrant("授权用户已不存在"));
        return support.issueTokens(user, clientId, stored.scope(), stored.nonce(), stored.authTime());
    }

    private Map<String, Object> refreshToken(Map<String, String> form) throws Exception {
        String clientId = form.get("client_id");
        support.validateClient(clientId);
        String raw = form.get("refresh_token");
        if (raw == null || raw.isBlank()) {
            throw OidcException.invalidGrant("缺少 refresh_token");
        }
        String hash = JwtSigner.sha256Hex(raw);
        RefreshRecord stored = repository.findRefresh(hash)
                .orElseThrow(() -> OidcException.invalidGrant("refresh_token 无效"));
        if (stored.revoked() || stored.expiresAt() <= JwtSigner.nowSeconds()) {
            throw OidcException.invalidGrant("refresh_token 已撤销或已过期");
        }
        if (!support.constantEquals(clientId, stored.clientId())) {
            throw OidcException.invalidGrant("client_id 不匹配");
        }
        if (!repository.revokeRefresh(hash)) {
            throw OidcException.invalidGrant("refresh_token 已被使用");
        }
        SsoUser user = repository.findUserBySub(stored.sub())
                .orElseThrow(() -> OidcException.invalidGrant("授权用户已不存在"));
        // 停用/删除用户后，未过期的 refresh_token 不能继续换取新的 access_token。
        if (!user.enabled()) {
            throw OidcException.invalidGrant("授权用户已停用");
        }
        return support.issueTokens(user, clientId, stored.scope(), null, JwtSigner.nowSeconds());
    }
}
