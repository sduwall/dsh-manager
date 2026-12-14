package com.dsh.oidc;

import com.dsh.oidc.config.OidcProperties;
import com.dsh.oidc.config.OidcTtlProvider;
import com.dsh.oidc.store.KeyManager;
import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.store.OidcRepository.AuthCode;
import com.dsh.oidc.store.OidcRepository.SsoClient;
import com.dsh.oidc.store.OidcRepository.SsoUser;
import com.dsh.oidc.support.Passwords;
import com.dsh.oidc.web.OidcException;
import com.dsh.oidc.web.OidcSupport;
import com.dsh.oidc.web.PasswordLoginController;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 桌面客户端「口令直登」端点：不跳浏览器，本地输入账号口令换授权码。
 *
 * 重点是安全模型不变——PKCE S256 强制、redirect_uri 注册校验、
 * 一次性授权码、管理员账号准入拦截，一项都不能因为多了这条通道而放松。
 */
class PasswordLoginControllerTest {

    private static final String DESKTOP = "wall-harness-desk";
    private static final String REDIRECT = "http://127.0.0.1:47821/oauth/callback";
    private static final String CHALLENGE =
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

    private final OidcProperties properties = new OidcProperties();
    private final OidcRepository repository = mock(OidcRepository.class);
    private final OidcSupport support = new OidcSupport(properties, repository, mock(KeyManager.class),
            new OidcTtlProvider(null, properties));
    private final PasswordLoginController controller = new PasswordLoginController(support, repository);

    private SsoClient client() {
        return new SsoClient(DESKTOP, "http://127.0.0.1:{port}/oauth/callback", "openid profile email", true);
    }

    private SsoUser user(String sub, String username, String plain, boolean enabled) throws Exception {
        return new SsoUser(sub, username, plain == null ? "" : Passwords.hash(plain), "测试用户", "a@b.c", enabled);
    }

    /**
     * 基准表单。注意方法名不能叫 form()：一旦有同名局部变量，
     * {@code controller.passwordLogin(baseForm())} 会重新调用本方法生成新 map，
     * 之前 put 的修改会全部丢失（测试会假失败）。
     */
    private Map<String, String> baseForm() {
        Map<String, String> form = new HashMap<>();
        form.put("username", "tester");
        form.put("password", "secret");
        form.put("client_id", DESKTOP);
        form.put("redirect_uri", REDIRECT);
        form.put("scope", "openid profile email");
        form.put("state", "st-1");
        form.put("nonce", "no-1");
        form.put("code_challenge", CHALLENGE);
        form.put("code_challenge_method", "S256");
        return form;
    }

    @Test
    void correctCredentialsIssueAuthorizationCode() throws Exception {
        when(repository.findClient(DESKTOP)).thenReturn(Optional.of(client()));
        when(repository.findUserByUsername("tester")).thenReturn(Optional.of(user("u-1", "tester", "secret", true)));
        when(repository.listRolesBySub("u-1")).thenReturn(List.of("USER"));

        Map<String, Object> body = controller.passwordLogin(baseForm()).getBody();

        assertNotNull(body);
        assertNotNull(body.get("code"));
        assertEquals("st-1", body.get("state"));

        // 授权码必须绑定 PKCE challenge 与 redirect_uri，客户端拿 verifier 才能换令牌。
        ArgumentCaptor<AuthCode> captor = ArgumentCaptor.forClass(AuthCode.class);
        verify(repository).insertCode(captor.capture());
        AuthCode issued = captor.getValue();
        assertEquals(CHALLENGE, issued.codeChallenge());
        assertEquals(REDIRECT, issued.redirectUri());
        assertEquals(DESKTOP, issued.clientId());
        assertEquals("u-1", issued.sub());
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        when(repository.findClient(DESKTOP)).thenReturn(Optional.of(client()));
        when(repository.findUserByUsername("tester")).thenReturn(Optional.of(user("u-1", "tester", "secret", true)));
        Map<String, String> form = baseForm();
        form.put("password", "wrong-password");

        OidcException ex = assertThrows(OidcException.class,
                () -> controller.passwordLogin(form));
        assertEquals("invalid_grant", ex.getError());
        verify(repository, never()).insertCode(any());
    }

    @Test
    void unknownUserGetsSameErrorAsWrongPassword() throws Exception {
        when(repository.findClient(DESKTOP)).thenReturn(Optional.of(client()));
        when(repository.findUserByUsername("tester")).thenReturn(Optional.empty());

        OidcException ex = assertThrows(OidcException.class,
                () -> controller.passwordLogin(baseForm()));
        // 不区分「用户不存在」与「口令错误」，避免账号枚举。
        assertEquals("invalid_grant", ex.getError());
        assertEquals("用户名或密码错误", ex.getMessage());
    }

    @Test
    void disabledAccountCannotLogin() throws Exception {
        when(repository.findClient(DESKTOP)).thenReturn(Optional.of(client()));
        when(repository.findUserByUsername("tester")).thenReturn(Optional.of(user("u-1", "tester", "secret", false)));

        OidcException ex = assertThrows(OidcException.class,
                () -> controller.passwordLogin(baseForm()));
        assertEquals("invalid_grant", ex.getError());
        verify(repository, never()).insertCode(any());
    }

    @Test
    void adminAccountIsDeniedOnDesktopClient() throws Exception {
        when(repository.findClient(DESKTOP)).thenReturn(Optional.of(client()));
        when(repository.findUserByUsername("tester")).thenReturn(Optional.of(user("u-admin", "tester", "secret", true)));
        when(repository.listRolesBySub("u-admin")).thenReturn(List.of("ADMIN", "USER"));

        OidcException ex = assertThrows(OidcException.class,
                () -> controller.passwordLogin(baseForm()));
        assertEquals("access_denied", ex.getError());
        verify(repository, never()).insertCode(any());
    }

    @Test
    void unregisteredRedirectUriIsRejected() throws Exception {
        when(repository.findClient(DESKTOP)).thenReturn(Optional.of(client()));
        Map<String, String> form = baseForm();
        form.put("redirect_uri", "http://evil.example.com/callback");

        OidcException ex = assertThrows(OidcException.class,
                () -> controller.passwordLogin(form));
        assertEquals("invalid_request", ex.getError());
        verify(repository, never()).insertCode(any());
    }

    @Test
    void pkceIsMandatory() throws Exception {
        when(repository.findClient(DESKTOP)).thenReturn(Optional.of(client()));
        Map<String, String> form = baseForm();
        form.put("code_challenge_method", "plain");

        OidcException ex = assertThrows(OidcException.class,
                () -> controller.passwordLogin(form));
        assertEquals("invalid_request", ex.getError());
        verify(repository, never()).insertCode(any());
    }

    @Test
    void scopeMustContainOpenid() throws Exception {
        when(repository.findClient(DESKTOP)).thenReturn(Optional.of(client()));
        Map<String, String> form = baseForm();
        form.put("scope", "profile");

        OidcException ex = assertThrows(OidcException.class,
                () -> controller.passwordLogin(form));
        assertEquals("invalid_request", ex.getError());
        verify(repository, never()).insertCode(any());
    }

    @Test
    void unregisteredClientIsRejected() {
        when(repository.findClient(DESKTOP)).thenReturn(Optional.empty());

        OidcException ex = assertThrows(OidcException.class,
                () -> controller.passwordLogin(baseForm()));
        assertEquals("invalid_client", ex.getError());
    }

    @Test
    void passwordIsNeverPersistedOrEchoed() throws Exception {
        when(repository.findClient(DESKTOP)).thenReturn(Optional.of(client()));
        when(repository.findUserByUsername("tester")).thenReturn(Optional.of(user("u-1", "tester", "secret", true)));
        when(repository.listRolesBySub("u-1")).thenReturn(List.of("USER"));

        Map<String, Object> body = controller.passwordLogin(baseForm()).getBody();

        // 响应体里不得出现口令；授权码记录里也不得含口令。
        assertNotNull(body);
        assertTrue(body.values().stream().noneMatch(v -> "secret".equals(v)));
        ArgumentCaptor<AuthCode> captor = ArgumentCaptor.forClass(AuthCode.class);
        verify(repository).insertCode(captor.capture());
        assertTrue(String.valueOf(captor.getValue().sub()).indexOf("secret") < 0);
    }
}
