package com.dsh.oidc.web;

import com.dsh.oidc.config.OidcProperties;
import com.dsh.oidc.config.OidcTtlProvider;
import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.store.OidcRepository.AuthCode;
import com.dsh.oidc.store.OidcRepository.LoginSession;
import com.dsh.oidc.store.OidcRepository.SsoClient;
import com.dsh.oidc.store.OidcRepository.SsoUser;
import com.dsh.oidc.support.JwtSigner;
import com.dsh.oidc.support.Passwords;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Authorization Code + PKCE 授权端点。会话 Cookie 让第二个客户端免密登录（SSO）。 */
@Controller
public class AuthorizeController {

    /** 本服务支持的 prompt 取值（OIDC Core 3.1.2.1）。 */
    private static final List<String> SUPPORTED_PROMPTS = List.of("none", "login", "select_account");

    private final OidcSupport support;
    private final OidcRepository repository;
    private final OidcProperties properties;
    private final OidcTtlProvider ttl;

    public AuthorizeController(OidcSupport support, OidcRepository repository, OidcProperties properties,
                               OidcTtlProvider ttl) {
        this.support = support;
        this.repository = repository;
        this.properties = properties;
        this.ttl = ttl;
    }

    @GetMapping("/authorize")
    public void authorize(@RequestParam Map<String, String> params,
                          HttpServletRequest request,
                          HttpServletResponse response) throws Exception {
        validate(params);
        String redirectUri = params.get("redirect_uri");
        Optional<LoginSession> session = currentSession(request);
        // prompt=none：禁止弹出任何交互界面，没有会话时只能按规范报错。
        boolean allowInteraction = !forbidsInteraction(params);
        if (session.isEmpty()) {
            if (!allowInteraction) {
                redirectError(response, redirectUri, "login_required",
                        "需要登录后才能继续", params.get("state"));
                return;
            }
            writeLoginPage(response, params, null, null);
            return;
        }
        // prompt=login / select_account：即使已有会话也必须重新输入凭证，
        // 这是「切换账号」的标准入口（OIDC Core 3.1.2.1）。
        if (allowInteraction && requiresReauthentication(params)) {
            writeLoginPage(response, params, null, currentAccountName(session.get()));
            return;
        }
        LoginSession login = session.get();
        // 客户端没有管理员概念：管控端专属角色（默认 ADMIN）的账号不能登录非管控端 client。
        // SSO 会话可能由管控端登录创建，所以必须在复用会话时也校验，而不只在表单登录时校验。
        // 按 OAuth2 规范回跳 error=access_denied，桌面客户端可据此给出明确提示。
        try {
            support.assertClientLoginAllowed(params.get("client_id"), login.sub());
        } catch (OidcException denied) {
            Map<String, String> errorQuery = new LinkedHashMap<>();
            errorQuery.put("error", "access_denied");
            errorQuery.put("error_description", denied.getMessage());
            errorQuery.put("state", params.get("state"));
            response.setHeader("Cache-Control", "no-store");
            response.sendRedirect(OidcSupport.appendQuery(redirectUri, errorQuery));
            return;
        }
        String code = JwtSigner.randomToken(32);
        repository.insertCode(new AuthCode(code, params.get("client_id"), login.sub(), redirectUri,
                params.get("scope"), params.get("nonce"), params.get("code_challenge"),
                JwtSigner.nowSeconds() + ttl.getCodeTtl(), login.authTime()));
        Map<String, String> query = new LinkedHashMap<>();
        query.put("code", code);
        query.put("state", params.get("state"));
        response.setHeader("Cache-Control", "no-store");
        response.sendRedirect(OidcSupport.appendQuery(redirectUri, query));
    }

    @PostMapping(value = "/authorize/login", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public void login(@RequestParam Map<String, String> form,
                      HttpServletResponse response) throws Exception {
        validate(form);
        String username = form.get("username");
        String password = form.get("password");
        Optional<SsoUser> found = username == null ? Optional.empty() : repository.findUserByUsername(username);
        if (found.isEmpty() || !found.get().enabled()
                || password == null || !Passwords.matches(password, found.get().passwordHash())) {
            writeLoginPage(response, form, "用户名或密码错误", null);
            return;
        }
        // 提前拦截：管理员账号不能登录桌面客户端，避免用户输完密码才看到拒绝。
        // 真正的强制判定仍在 /authorize 与 /token（issueTokens）两处，防止绕过。
        try {
            support.assertClientLoginAllowed(form.get("client_id"), found.get().sub());
        } catch (OidcException denied) {
            writeLoginPage(response, form, denied.getMessage(), null);
            return;
        }
        long now = JwtSigner.nowSeconds();
        String sessionId = JwtSigner.randomToken(32);
        repository.insertSession(new LoginSession(sessionId, found.get().sub(), now,
                now + ttl.getSessionTtl()));
        response.addHeader("Set-Cookie", SsoSessions.sessionCookie(sessionId,
                (int) ttl.getSessionTtl(), properties.isSecureCookie(), properties.getSameSite()));
        Map<String, String> params = new LinkedHashMap<>(form);
        params.remove("username");
        params.remove("password");
        // 凭证已重新校验，prompt=login 的诉求已满足。必须把 prompt / max_age 摘掉，
        // 否则重定向回 /authorize 会再次触发强制重新认证，陷入「登录页 → 登录页」死循环。
        params.remove("prompt");
        params.remove("max_age");
        response.setHeader("Cache-Control", "no-store");
        response.sendRedirect(OidcSupport.appendQuery("/authorize", params));
    }

    private SsoClient validate(Map<String, String> params) {
        if (!"code".equals(params.get("response_type"))) {
            throw OidcException.invalidRequest("仅支持 response_type=code");
        }
        if (!"S256".equals(params.get("code_challenge_method"))) {
            throw OidcException.invalidRequest("本服务强制 PKCE，仅支持 S256");
        }
        String challenge = params.get("code_challenge");
        if (challenge == null || challenge.isBlank() || challenge.length() < 43) {
            throw OidcException.invalidRequest("缺少合法的 code_challenge");
        }
        String scope = params.get("scope");
        if (scope == null || !Arrays.asList(OidcSupport.scopesOf(scope)).contains("openid")) {
            throw OidcException.invalidRequest("scope 必须包含 openid");
        }
        validatePrompt(params.get("prompt"));
        SsoClient client = support.validateClient(params.get("client_id"));
        support.requireRedirect(client, params.get("redirect_uri"));
        return client;
    }

    /**
     * 校验 prompt 取值（OIDC Core 3.1.2.1）。
     *
     * <p>本服务支持 none / login / select_account。prompt=none 不得与其它取值共存，
     * 规范要求此时 RP 必须能处理 login_required 错误。
     */
    private void validatePrompt(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            return;
        }
        for (String value : prompt.trim().split("\\s+")) {
            if (value.isEmpty()) {
                continue;
            }
            if (!SUPPORTED_PROMPTS.contains(value)) {
                throw OidcException.invalidRequest("不支持的 prompt 取值：" + value);
            }
        }
        List<String> values = Arrays.stream(prompt.trim().split("\\s+"))
                .filter(item -> !item.isEmpty()).toList();
        if (values.contains("none") && values.size() > 1) {
            throw OidcException.invalidRequest("prompt=none 不能与其它取值同时使用");
        }
    }

    /**
     * 是否要求重新认证（忽略已有会话，强制回到登录页）。
     *
     * <p>两种触发方式（OIDC Core 3.1.2.1）：
     * <ul>
     *   <li>prompt=login / select_account：显式要求重新认证；select_account 本就用于「请换一个账号」</li>
     *   <li>max_age=0：规范中与 prompt=login 等价的写法</li>
     * </ul>
     */
    static boolean requiresReauthentication(Map<String, String> params) {
        String prompt = params.get("prompt");
        if (prompt != null && !prompt.isBlank()) {
            for (String value : prompt.trim().split("\\s+")) {
                if ("login".equals(value) || "select_account".equals(value)) {
                    return true;
                }
            }
        }
        String maxAge = params.get("max_age");
        if (maxAge != null && !maxAge.isBlank()) {
            try {
                return Long.parseLong(maxAge.trim()) == 0L;
            } catch (NumberFormatException ignored) {
                // max_age 不是合法数字时按未指定处理
            }
        }
        return false;
    }

    /** prompt=none：禁止任何交互界面，没有会话时必须直接报错。 */
    static boolean forbidsInteraction(Map<String, String> params) {
        String prompt = params.get("prompt");
        if (prompt == null || prompt.isBlank()) {
            return false;
        }
        for (String value : prompt.trim().split("\\s+")) {
            if ("none".equals(value)) {
                return true;
            }
        }
        return false;
    }

    /** 查出会话对应的用户名，用于在登录页提示「当前账号为 X，可直接输入其它账号切换」。 */
    private String currentAccountName(LoginSession session) {
        return repository.findUserBySub(session.sub())
                .map(SsoUser::username)
                .orElse(null);
    }

    /** 按 OAuth2 规范回跳 error（用于 prompt=none 无会话的场景）。 */
    private void redirectError(HttpServletResponse response, String redirectUri,
                               String error, String description, String state) throws Exception {
        Map<String, String> errorQuery = new LinkedHashMap<>();
        errorQuery.put("error", error);
        errorQuery.put("error_description", description);
        errorQuery.put("state", state);
        response.setHeader("Cache-Control", "no-store");
        response.sendRedirect(OidcSupport.appendQuery(redirectUri, errorQuery));
    }

    Optional<LoginSession> currentSession(HttpServletRequest request) {
        return SsoSessions.current(request, repository);
    }

    private void writeLoginPage(HttpServletResponse response, Map<String, String> params,
                                String error, String currentAccount) throws Exception {
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/html;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        StringBuilder html = new StringBuilder(1400);
        html.append("<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">");
        html.append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">");
        html.append("<title>统一登录</title><style>");
        html.append("body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;");
        html.append("background:#f5f6f8;font:14px/1.6 system-ui,-apple-system,sans-serif;color:#1f2329}");
        html.append(".card{width:320px;padding:28px;background:#fff;border:1px solid #e5e6eb;border-radius:12px}");
        html.append("h1{font-size:18px;font-weight:500;margin:0 0 4px}p{color:#86909c;margin:0 0 20px}");
        html.append("label{display:block;margin-bottom:14px;color:#4e5969}");
        html.append("input{display:block;width:100%;box-sizing:border-box;margin-top:6px;padding:9px 10px;");
        html.append("border:1px solid #c9cdd4;border-radius:6px;font-size:14px}");
        html.append("button{width:100%;padding:10px;border:0;border-radius:6px;background:#165dff;color:#fff;font-size:14px;cursor:pointer}");
        html.append(".err{color:#f53f3f;margin:0 0 14px}");
        html.append(".switch{background:#f2f3f5;border-radius:6px;padding:10px 12px;margin:0 0 18px;font-size:13px;color:#4e5969}");
        html.append("</style></head><body><form class=\"card\" method=\"post\" action=\"/authorize/login\">");
        html.append("<h1>统一登录</h1><p>使用平台账号继续访问</p>");
        if (error != null) {
            html.append("<div class=\"err\">").append(OidcSupport.html(error)).append("</div>");
        }
        if (currentAccount != null && !currentAccount.isBlank()) {
            html.append("<div class=\"switch\">当前浏览器已登录 <b>")
                    .append(OidcSupport.html(currentAccount))
                    .append("</b>，如需换账号请直接输入其它账号登录。</div>");
        }
        for (Map.Entry<String, String> entry : params.entrySet()) {
            String key = entry.getKey();
            if ("username".equals(key) || "password".equals(key)) {
                continue;
            }
            html.append("<input type=\"hidden\" name=\"").append(OidcSupport.html(key))
                    .append("\" value=\"").append(OidcSupport.html(entry.getValue())).append("\">");
        }
        html.append("<label>用户名<input name=\"username\" autocomplete=\"username\" required autofocus></label>");
        html.append("<label>密码<input name=\"password\" type=\"password\" autocomplete=\"current-password\" required></label>");
        html.append("<button type=\"submit\">登录</button></form></body></html>");
        response.getWriter().write(html.toString());
    }
}
