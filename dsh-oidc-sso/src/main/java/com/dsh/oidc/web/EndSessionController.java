package com.dsh.oidc.web;

import com.dsh.oidc.config.OidcProperties;
import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.store.OidcRepository.SsoClient;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.LinkedHashMap;
import java.util.Map;

/** RP-Initiated Logout：清除 SSO 会话，可选按白名单跳回客户端。 */
@Controller
public class EndSessionController {

    private final OidcSupport support;
    private final OidcRepository repository;
    private final OidcProperties properties;

    public EndSessionController(OidcSupport support, OidcRepository repository, OidcProperties properties) {
        this.support = support;
        this.repository = repository;
        this.properties = properties;
    }

    @RequestMapping(value = "/end_session", method = {RequestMethod.GET, RequestMethod.POST})
    public void logout(HttpServletRequest request, HttpServletResponse response,
                       @RequestParam(name = "client_id", required = false) String clientId,
                       @RequestParam(name = "post_logout_redirect_uri", required = false) String redirectUri,
                       @RequestParam(name = "state", required = false) String state) throws Exception {
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie cookie : cookies) {
                if (SsoSessions.COOKIE.equals(cookie.getName())) {
                    repository.deleteSession(cookie.getValue());
                    break;
                }
            }
        }
        response.addHeader("Set-Cookie", SsoSessions.sessionCookie("", 0,
                properties.isSecureCookie(), properties.getSameSite()));
        response.setHeader("Cache-Control", "no-store");
        String target = null;
        // RP-Initiated Logout 的回跳地址与登录 redirect_uri 是两套白名单，必须精确匹配，
        // 不能复用 redirectAllowed（登录回调是 /oidc/callback，登出回跳通常是 /login）。
        if (redirectUri != null
                && properties.contains(properties.getPostLogoutRedirectUris(), redirectUri)) {
            boolean clientOk = clientId == null || clientId.isBlank();
            if (!clientOk) {
                try {
                    SsoClient client = support.validateClient(clientId);
                    clientOk = client != null;
                } catch (OidcException ignored) {
                    clientOk = false;
                }
            }
            if (clientOk) {
                Map<String, String> query = new LinkedHashMap<>();
                query.put("state", state);
                target = OidcSupport.appendQuery(redirectUri, query);
            }
        }
        if (target != null) {
            response.sendRedirect(target);
            return;
        }
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/html;charset=UTF-8");
        response.getWriter().write("<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<title>已退出</title></head><body style=\"font:14px/1.6 system-ui;padding:40px\">"
                + "<h1 style=\"font-size:18px;font-weight:500\">已退出登录</h1>"
                + "<p>统一登录会话已结束，请关闭此窗口。</p></body></html>");
    }
}
