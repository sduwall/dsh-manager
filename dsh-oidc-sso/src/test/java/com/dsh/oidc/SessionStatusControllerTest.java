package com.dsh.oidc;

import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.store.OidcRepository.LoginSession;
import com.dsh.oidc.store.OidcRepository.SsoUser;
import com.dsh.oidc.web.SessionStatusController;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 会话状态端点：让登录页知道「这台浏览器当前登录成谁」。
 *
 * <p>背景：/authorize 默认静默复用浏览器里的会话 Cookie，用户点登录按钮前
 * 并不知道会进入哪个账号。本端点把账号查出来给 RP 展示。
 *
 * <p>重点验证三件事：有会话时能查到账号；确实没有会话时如实报告；
 * 以及 cookiePresent 能区分「没有登录」与「这次请求没带上 Cookie」（跨站场景）。
 */
class SessionStatusControllerTest {

    private final OidcRepository repository = mock(OidcRepository.class);
    private final SessionStatusController controller = new SessionStatusController(repository);

    private HttpServletRequest requestWithSession(String sessionId) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getCookies()).thenReturn(new Cookie[]{new Cookie("dsh_oidc_session", sessionId)});
        return request;
    }

    private HttpServletRequest requestWithoutSession() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getCookies()).thenReturn(new Cookie[0]);
        return request;
    }

    @Test
    void validSessionReportsAccount() {
        when(repository.findSession("sess-1")).thenReturn(Optional.of(
                new LoginSession("sess-1", "u-1", 100L, Long.MAX_VALUE)));
        when(repository.findUserBySub("u-1")).thenReturn(Optional.of(
                new SsoUser("u-1", "admin", "hash", "管理员", "a@e.c", true)));

        ResponseEntity<Map<String, Object>> resp = controller.status(requestWithSession("sess-1"));
        Map<String, Object> body = resp.getBody();

        assertTrue((Boolean) body.get("authenticated"));
        assertTrue((Boolean) body.get("cookiePresent"));
        assertEquals("admin", body.get("username"));
        assertEquals("管理员", body.get("displayName"));
        assertEquals("u-1", body.get("sub"));
    }

    @Test
    void noSessionReportsNotAuthenticated() {
        when(repository.findSession("sess-1")).thenReturn(Optional.empty());

        ResponseEntity<Map<String, Object>> resp = controller.status(requestWithSession("sess-1"));
        Map<String, Object> body = resp.getBody();

        assertFalse((Boolean) body.get("authenticated"));
        // Cookie 带上了但没有有效会话 → 这台浏览器确实没登录
        assertTrue((Boolean) body.get("cookiePresent"));
        assertFalse(body.containsKey("username"));
    }

    /**
     * 跨站场景：会话 Cookie 是 SameSite=Lax，跨站 XHR 不会携带它。
     * 此时 IdP 收到请求却看不到 Cookie，不能断言「这台浏览器没有登录」，
     * 否则登录页会错误地告诉用户"请去登录"。
     */
    @Test
    void missingCookieIsDistinguishedFromNoSession() {
        ResponseEntity<Map<String, Object>> resp = controller.status(requestWithoutSession());
        Map<String, Object> body = resp.getBody();

        assertFalse((Boolean) body.get("authenticated"));
        assertFalse((Boolean) body.get("cookiePresent"));
    }

    /** 会话还在但账号被删了：按未登录处理，避免登录页展示幽灵账号。 */
    @Test
    void deletedAccountIsTreatedAsNotAuthenticated() {
        when(repository.findSession("sess-1")).thenReturn(Optional.of(
                new LoginSession("sess-1", "gone", 100L, Long.MAX_VALUE)));
        when(repository.findUserBySub("gone")).thenReturn(Optional.empty());

        ResponseEntity<Map<String, Object>> resp = controller.status(requestWithSession("sess-1"));
        Map<String, Object> body = resp.getBody();

        assertFalse((Boolean) body.get("authenticated"));
        assertTrue((Boolean) body.get("cookiePresent"));
    }
}
