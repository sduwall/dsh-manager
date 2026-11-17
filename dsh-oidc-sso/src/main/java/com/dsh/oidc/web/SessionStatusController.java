package com.dsh.oidc.web;

import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.store.OidcRepository.LoginSession;
import com.dsh.oidc.store.OidcRepository.SsoUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 当前浏览器 SSO 会话状态：告诉 RP「这台浏览器已经登录成谁」。
 *
 * <p>存在的理由：/authorize 默认会静默复用浏览器里的会话 Cookie，用户在登录页
 * 点「使用统一身份认证登录」时并不知道自己会被登录成哪个账号——尤其是这台机器
 * 上还留着别人的会话时。本端点让 RP 在跳转前就把账号显示出来，用户可自行决定
 * 是否改用 prompt=login 换账号。
 *
 * <p>只返回调用方自己浏览器 Cookie 对应的账号，不泄露任何令牌；
 * 跨源读取由 CORS 白名单（security.auth 之外的 dsh.oidc.allowed-origins）限定。
 */
@RestController
public class SessionStatusController {

    private final OidcRepository repository;

    public SessionStatusController(OidcRepository repository) {
        this.repository = repository;
    }

    @GetMapping("/session/status")
    public ResponseEntity<Map<String, Object>> status(HttpServletRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        // cookiePresent 区分「本来就没有会话」和「会话存在但这次请求没带上 Cookie」。
        // 后者发生在跨站场景：会话 Cookie 默认 SameSite=Lax，跨站的 XHR 不会携带它
        // （配成 None 时则会携带），此时 RP 不能断言"这台浏览器没有登录"。
        boolean cookiePresent = SsoSessions.hasCookie(request);
        Optional<LoginSession> session = SsoSessions.current(request, repository);
        body.put("cookiePresent", cookiePresent);
        if (session.isEmpty()) {
            body.put("authenticated", false);
            return ResponseEntity.ok().header("Cache-Control", "no-store").body(body);
        }
        Optional<SsoUser> user = repository.findUserBySub(session.get().sub());
        if (user.isEmpty()) {
            // 会话存在但账号已被删除：按未登录处理，避免登录页展示幽灵账号。
            body.put("authenticated", false);
            return ResponseEntity.ok().header("Cache-Control", "no-store").body(body);
        }
        body.put("authenticated", true);
        body.put("sub", user.get().sub());
        body.put("username", user.get().username());
        body.put("displayName", user.get().name());
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(body);
    }
}
