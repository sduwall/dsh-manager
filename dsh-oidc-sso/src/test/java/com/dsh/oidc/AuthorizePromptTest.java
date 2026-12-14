package com.dsh.oidc;

import com.dsh.oidc.config.OidcProperties;
import com.dsh.oidc.config.OidcTtlProvider;
import com.dsh.oidc.store.KeyManager;
import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.store.OidcRepository.LoginSession;
import com.dsh.oidc.store.OidcRepository.SsoClient;
import com.dsh.oidc.store.OidcRepository.SsoUser;
import com.dsh.oidc.support.Passwords;
import com.dsh.oidc.web.AuthorizeController;
import com.dsh.oidc.web.OidcSupport;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 「切换账号」：IdP 对 prompt 参数的处理。
 *
 * <p>背景：浏览器里通常还留着 IdP 的会话 Cookie，/authorize 默认会静默复用它，
 * 于是「点登录」永远回到旧账号，用户没有输入新账号的机会。OIDC Core 3.1.2.1
 * 的 prompt=login 就是为此定义的强制重新认证指令。
 *
 * <p>重点验证两件事：强制重新认证真的生效；以及登录成功后重定向回 /authorize
 * 时不会再次触发强制认证（否则就是「登录页 → 登录页」死循环）。
 */
class AuthorizePromptTest {

    private static final String CONSOLE = "dsh-manager-console";
    private static final String REDIRECT = "http://127.0.0.1:5173/oidc/callback";
    private static final String CHALLENGE =
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

    private final OidcProperties properties = new OidcProperties();
    private final OidcRepository repository = mock(OidcRepository.class);
    private final OidcTtlProvider ttl = new OidcTtlProvider(null, properties);
    private final OidcSupport support = new OidcSupport(properties, repository, mock(KeyManager.class), ttl);
    private final AuthorizeController controller = new AuthorizeController(support, repository, properties, ttl);

    private SsoClient client() {
        return new SsoClient(CONSOLE, REDIRECT, "openid profile email", true);
    }

    /** 基准查询参数：模拟管控端 SPA 发起的授权请求。 */
    private Map<String, String> baseParams() {
        Map<String, String> params = new HashMap<>();
        params.put("response_type", "code");
        params.put("client_id", CONSOLE);
        params.put("redirect_uri", REDIRECT);
        params.put("scope", "openid profile email");
        params.put("state", "st-1");
        params.put("nonce", "no-1");
        params.put("code_challenge", CHALLENGE);
        params.put("code_challenge_method", "S256");
        return params;
    }

    /** 带有效会话 Cookie 的请求（模拟浏览器里已有 IdP 登录态）。 */
    private HttpServletRequest requestWithSession(String sessionId) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getCookies()).thenReturn(new Cookie[]{new Cookie("dsh_oidc_session", sessionId)});
        return request;
    }

    @Test
    void withoutPromptExistingSessionIsReusedSilently() throws Exception {
        when(repository.findClient(CONSOLE)).thenReturn(Optional.of(client()));
        when(repository.findSession("sess-1")).thenReturn(Optional.of(
                new LoginSession("sess-1", "u-1", 100L, Long.MAX_VALUE)));
        when(repository.listRolesBySub("u-1")).thenReturn(List.of("USER"));

        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.authorize(baseParams(), requestWithSession("sess-1"), response);

        // 默认行为不变：有会话就直接签发授权码，不出登录页。
        assertEquals(302, response.getStatus());
        assertTrue(response.getRedirectedUrl().contains("code="));
        verify(repository).insertCode(any());
    }

    @Test
    void promptLoginForcesReauthenticationEvenWithValidSession() throws Exception {
        when(repository.findClient(CONSOLE)).thenReturn(Optional.of(client()));
        when(repository.findSession("sess-1")).thenReturn(Optional.of(
                new LoginSession("sess-1", "u-1", 100L, Long.MAX_VALUE)));
        when(repository.findUserBySub("u-1")).thenReturn(Optional.of(
                new SsoUser("u-1", "olduser", "hash", "旧用户", "o@e.c", true)));

        Map<String, String> params = baseParams();
        params.put("prompt", "login");

        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.authorize(params, requestWithSession("sess-1"), response);

        // 必须回到登录页（而不是直接签发授权码），否则用户无法换账号。
        assertEquals(200, response.getStatus());
        String html = response.getContentAsString();
        assertTrue(html.contains("name=\"username\""), "应输出登录表单");
        // 提示当前账号，方便用户确认是否要换人。
        assertTrue(html.contains("olduser"), "应提示当前已登录账号");
        // 关键：此时不得签发任何授权码。
        verify(repository, never()).insertCode(any());
    }

    @Test
    void promptSelectAccountAlsoForcesReauthentication() throws Exception {
        when(repository.findClient(CONSOLE)).thenReturn(Optional.of(client()));
        when(repository.findSession("sess-1")).thenReturn(Optional.of(
                new LoginSession("sess-1", "u-1", 100L, Long.MAX_VALUE)));

        Map<String, String> params = baseParams();
        params.put("prompt", "select_account");

        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.authorize(params, requestWithSession("sess-1"), response);

        assertEquals(200, response.getStatus());
        verify(repository, never()).insertCode(any());
    }

    @Test
    void maxAgeZeroForcesReauthentication() throws Exception {
        when(repository.findClient(CONSOLE)).thenReturn(Optional.of(client()));
        when(repository.findSession("sess-1")).thenReturn(Optional.of(
                new LoginSession("sess-1", "u-1", 100L, Long.MAX_VALUE)));

        Map<String, String> params = baseParams();
        params.put("max_age", "0");

        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.authorize(params, requestWithSession("sess-1"), response);

        assertEquals(200, response.getStatus());
        verify(repository, never()).insertCode(any());
    }

    @Test
    void promptNoneWithoutSessionReturnsLoginRequired() throws Exception {
        when(repository.findClient(CONSOLE)).thenReturn(Optional.of(client()));

        Map<String, String> params = baseParams();
        params.put("prompt", "none");

        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.authorize(params, mock(HttpServletRequest.class), response);

        // prompt=none 不得展示任何交互界面，只能按规范回跳错误。
        assertEquals(302, response.getStatus());
        assertTrue(response.getRedirectedUrl().contains("error=login_required"));
        verify(repository, never()).insertCode(any());
    }

    @Test
    void promptNoneWithSessionStillIssuesCode() throws Exception {
        when(repository.findClient(CONSOLE)).thenReturn(Optional.of(client()));
        when(repository.findSession("sess-1")).thenReturn(Optional.of(
                new LoginSession("sess-1", "u-1", 100L, Long.MAX_VALUE)));
        when(repository.listRolesBySub("u-1")).thenReturn(List.of("USER"));

        Map<String, String> params = baseParams();
        params.put("prompt", "none");

        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.authorize(params, requestWithSession("sess-1"), response);

        assertEquals(302, response.getStatus());
        assertTrue(response.getRedirectedUrl().contains("code="));
    }

    @Test
    void unsupportedPromptValueIsRejected() {
        when(repository.findClient(CONSOLE)).thenReturn(Optional.of(client()));

        Map<String, String> params = baseParams();
        params.put("prompt", "bogus");

        assertThrowsOidc(() -> controller.authorize(params, mock(HttpServletRequest.class),
                new MockHttpServletResponse()));
    }

    @Test
    void promptNoneCannotBeCombinedWithOtherValues() {
        when(repository.findClient(CONSOLE)).thenReturn(Optional.of(client()));

        Map<String, String> params = baseParams();
        params.put("prompt", "none login");

        assertThrowsOidc(() -> controller.authorize(params, mock(HttpServletRequest.class),
                new MockHttpServletResponse()));
    }

    /**
     * 登录成功后重定向回 /authorize 时必须剥离 prompt / max_age，
     * 否则 /authorize 会再次要求重新认证，用户永远停在登录页（死循环）。
     */
    @Test
    void successfulLoginStripsPromptBeforeRedirectingBack() throws Exception {
        when(repository.findClient(CONSOLE)).thenReturn(Optional.of(client()));
        when(repository.findUserByUsername("newuser")).thenReturn(Optional.of(
                new SsoUser("u-2", "newuser", Passwords.hash("secret"), "新用户", "n@e.c", true)));
        when(repository.listRolesBySub("u-2")).thenReturn(List.of("USER"));

        Map<String, String> form = baseParams();
        form.put("username", "newuser");
        form.put("password", "secret");
        form.put("prompt", "login");

        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.login(form, response);

        assertEquals(302, response.getStatus());
        String location = response.getRedirectedUrl();
        assertFalse(location.contains("prompt="), "重定向不得再带 prompt，否则会死循环：" + location);
        assertFalse(location.contains("max_age="), "重定向不得再带 max_age，否则会死循环：" + location);
        // 也不得把口令带回去。
        assertFalse(location.contains("secret"));
        assertFalse(location.contains("password"));
        assertTrue(location.contains("state=st-1"));
    }

    @Test
    void loginFailureKeepsPromptSoRetryStillForcesReauth() throws Exception {
        when(repository.findClient(CONSOLE)).thenReturn(Optional.of(client()));
        when(repository.findUserByUsername("wrong")).thenReturn(Optional.of(
                new SsoUser("u-3", "wrong", Passwords.hash("secret"), "错用户", "w@e.c", true)));

        Map<String, String> form = baseParams();
        form.put("username", "wrong");
        form.put("password", "bad-password");
        form.put("prompt", "login");

        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.login(form, response);

        // 口令错误要留在登录页，且 prompt 必须保留（否则重试就变成静默复用旧会话了）。
        assertEquals(200, response.getStatus());
        assertTrue(response.getContentAsString().contains("name=\"prompt\""));
        verify(repository, never()).insertSession(any());
    }

    private static void assertThrowsOidc(ThrowingAction action) {
        try {
            action.run();
        } catch (com.dsh.oidc.web.OidcException e) {
            assertNotNull(e.getMessage());
            return;
        } catch (Exception e) {
            throw new AssertionError("应当抛出 OidcException，实际抛出：" + e, e);
        }
        throw new AssertionError("应当抛出 OidcException");
    }

    /** 允许受检异常的断言动作。 */
    @FunctionalInterface
    private interface ThrowingAction {
        void run() throws Exception;
    }
}
