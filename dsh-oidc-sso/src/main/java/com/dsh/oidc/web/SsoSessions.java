package com.dsh.oidc.web;

import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.store.OidcRepository.LoginSession;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import java.util.Optional;

/**
 * SSO 会话 Cookie 的统一入口：名字、读取与构建都集中在这里，
 * 授权端点（/authorize）、登出端点（/end_session）与会话状态端点（/session/status）共用。
 */
public final class SsoSessions {

    /** SSO 会话 Cookie 名。HttpOnly：浏览器脚本读不到，只能由服务端读取。 */
    public static final String COOKIE = "dsh_oidc_session";

    private SsoSessions() {
    }

    /**
     * 构建 Set-Cookie 头。
     *
     * <p>关键约束：现代浏览器要求 {@code SameSite=None} 必须同时带 {@code Secure}，
     * 否则整枚 Cookie 会被丢弃（用户表现为「每次都要重新登录」）。所以这里在
     * sameSite=None 时无条件补上 Secure，避免生产配错后会话静默失效。
     */
    public static String sessionCookie(String id, int maxAge, boolean secure, String sameSite) {
        String value = COOKIE + "=" + id + "; Path=/; HttpOnly; SameSite=" + sameSite + "; Max-Age=" + maxAge;
        boolean useSecure = secure || "None".equalsIgnoreCase(sameSite);
        return useSecure ? value + "; Secure" : value;
    }

    /** 请求里是否带了 SSO 会话 Cookie（不管会话本身是否还有效）。 */
    public static boolean hasCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return false;
        }
        for (Cookie cookie : cookies) {
            if (COOKIE.equals(cookie.getName())) {
                return true;
            }
        }
        return false;
    }

    /** 取出请求携带的 SSO 会话；没有 Cookie、Cookie 无效或已过期都返回空。 */
    public static Optional<LoginSession> current(HttpServletRequest request, OidcRepository repository) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie cookie : cookies) {
            if (COOKIE.equals(cookie.getName())) {
                return repository.findSession(cookie.getValue());
            }
        }
        return Optional.empty();
    }
}
