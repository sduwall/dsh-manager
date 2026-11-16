package com.dsh.oidc.web;

import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.store.OidcRepository.AuthCode;
import com.dsh.oidc.store.OidcRepository.SsoClient;
import com.dsh.oidc.store.OidcRepository.SsoUser;
import com.dsh.oidc.support.JwtSigner;
import com.dsh.oidc.support.Passwords;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 桌面客户端「口令直登」端点：在客户端内直接输入用户名/口令换取授权码。
 *
 * <p>存在的唯一理由是桌面客户端不方便拉起系统浏览器（无头环境 / 远程桌面 / 浏览器未登录）。
 * 它并不替代标准流程，而是标准 Authorization Code + PKCE 的等价入口：
 *
 * <ul>
 *   <li>仍然签发一次性 authorization code，客户端仍须用 code_verifier 换令牌，
 *       PKCE 绑定、授权码一次性、refresh_token 轮换等约束全部保留；</li>
 *   <li>不放宽任何准入策略：客户端准入（{@code assertClientLoginAllowed}）、
 *       redirect_uri 注册校验、账号启用状态、PKCE S256 强制要求都照常执行；</li>
 *   <li>不新增 grant_type，也不接受口令直接换令牌，避免把口令暴露给令牌端点。</li>
 * </ul>
 *
 * <p>口令只用于本次校验，不落库、不入日志、不进入任何令牌声明。
 */
@RestController
public class PasswordLoginController {

    private final OidcSupport support;
    private final OidcRepository repository;

    public PasswordLoginController(OidcSupport support, OidcRepository repository) {
        this.support = support;
        this.repository = repository;
    }

    @PostMapping(value = "/password_login", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Map<String, Object>> passwordLogin(@RequestParam Map<String, String> form)
            throws Exception {
        String clientId = form.get("client_id");
        SsoClient client = support.validateClient(clientId);
        String redirectUri = form.get("redirect_uri");
        support.requireRedirect(client, redirectUri);

        // 与 /authorize 完全一致的 PKCE 与 scope 约束，不给直连通道开后门。
        if (!"S256".equals(form.get("code_challenge_method"))) {
            throw OidcException.invalidRequest("本服务强制 PKCE，仅支持 S256");
        }
        String challenge = form.get("code_challenge");
        if (challenge == null || challenge.isBlank() || challenge.length() < 43) {
            throw OidcException.invalidRequest("缺少合法的 code_challenge");
        }
        String scope = form.get("scope");
        if (scope == null || !Arrays.asList(OidcSupport.scopesOf(scope)).contains("openid")) {
            throw OidcException.invalidRequest("scope 必须包含 openid");
        }

        String username = form.get("username");
        String password = form.get("password");
        Optional<SsoUser> found = username == null ? Optional.empty() : repository.findUserByUsername(username);
        if (found.isEmpty() || !found.get().enabled()
                || password == null || !Passwords.matches(password, found.get().passwordHash())) {
            // 与 /authorize/login 保持同一套提示文案，不区分「用户不存在」与「口令错误」。
            throw new OidcException("invalid_grant", "用户名或密码错误", 400);
        }

        // 准入策略与浏览器流程一致：管控端专属角色的账号不能登录非管控端客户端。
        try {
            support.assertClientLoginAllowed(clientId, found.get().sub());
        } catch (OidcException denied) {
            throw denied;
        }

        long now = JwtSigner.nowSeconds();
        String code = JwtSigner.randomToken(32);
        String nonce = form.get("nonce");
        repository.insertCode(new AuthCode(code, clientId, found.get().sub(), redirectUri,
                scope, nonce, challenge, now + support.properties().getCodeTtl(), now));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        // 回显 state 让客户端自行比对（与浏览器回调同一约定）。
        body.put("state", form.get("state"));
        body.put("token_type", "Bearer");
        return ResponseEntity.ok()
                .header("Cache-Control", "no-store")
                .header("Pragma", "no-cache")
                .body(body);
    }
}
