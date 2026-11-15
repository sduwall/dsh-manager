package com.dsh.manager.service.auth;

import com.dsh.manager.config.SecurityAuthProperties;
import com.dsh.manager.exception.AuthException;
import com.dsh.manager.service.config.GeneralSettingService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * AuthFilter 默认拒绝策略：新接口自动受保护，只有通用配置表登记的路径才匿名放行。
 *
 * <p>重点验证「配置表改值即时生效」：mock 的 {@code GeneralSettingService.getValue} 返回值变化
 * 模拟管理端保存配置后快照刷新，过滤器不应持有启动时读到的旧清单。
 */
class AuthFilterTest {

    private final SecurityAuthProperties properties = new SecurityAuthProperties();
    private final GeneralSettingService settings = mock(GeneralSettingService.class);
    private final AuthPermitPaths permitPaths = new AuthPermitPaths(settings, properties);
    private final TokenAuthProvider provider = mock(TokenAuthProvider.class);
    private final AuthFilter filter = new AuthFilter(provider, new ObjectMapper(), permitPaths);

    /** 模拟通用配置快照里的 authPermitAllPaths；null = 配置表缺这一行。 */
    private void dbSetting(String raw) {
        when(settings.getValue(AuthPermitPaths.SETTING_KEY)).thenReturn(raw);
    }

    private static MockHttpServletRequest request(String method, String uri) {
        return new MockHttpServletRequest(method, uri);
    }

    @Test
    void everyPathIsProtectedByDefault() {
        dbSetting(null); // 配置表缺行 + 启动兜底为空 => 零豁免
        assertFalse(filter.shouldNotFilter(request("GET", "/")));
        assertFalse(filter.shouldNotFilter(request("POST", "/api/v1/auth/register")));
        assertFalse(filter.shouldNotFilter(request("GET", "/api/v1/users/me")));
        assertFalse(filter.shouldNotFilter(request("POST", "/api/v1/admin/rate-limit/setting/get")));
        assertFalse(filter.shouldNotFilter(request("GET", "/actuator/health")));
        // 关键：以后新加的接口无需登记，自动受保护
        assertFalse(filter.shouldNotFilter(request("GET", "/api/v1/some-brand-new-endpoint")));
    }

    @Test
    void onlyConfiguredPathsAreExempt() {
        dbSetting("/api/v1/auth/register");
        assertTrue(filter.shouldNotFilter(request("POST", "/api/v1/auth/register")));
        // 精确匹配，不能被路径前缀绕过
        assertFalse(filter.shouldNotFilter(request("POST", "/api/v1/auth/register/extra")));
        assertFalse(filter.shouldNotFilter(request("POST", "/api/v1/auth/login")));
        assertFalse(filter.shouldNotFilter(request("GET", "/api/v1/users/me")));
    }

    /** 清单是配置表里的一个字符串：支持逗号分隔与 Ant 通配，清空即零豁免。 */
    @Test
    void exemptionListIsFullyConfigurable() {
        dbSetting("/actuator/health,/public/**");
        assertTrue(filter.shouldNotFilter(request("GET", "/actuator/health")));
        assertTrue(filter.shouldNotFilter(request("GET", "/public/docs/page")));
        assertFalse(filter.shouldNotFilter(request("GET", "/publicity")));
        assertFalse(filter.shouldNotFilter(request("POST", "/api/v1/auth/register")));

        dbSetting(""); // 管理员清空清单 = 所有接口都要鉴权
        assertFalse(filter.shouldNotFilter(request("GET", "/actuator/health")));
        assertFalse(filter.shouldNotFilter(request("GET", "/public/docs/page")));
    }

    /** 核心诉求：配置表改值后下一次请求就按新清单判定，不需要重启服务 / 重新打包。 */
    @Test
    void configTableChangeTakesEffectImmediately() {
        dbSetting("/api/v1/auth/register");
        assertTrue(filter.shouldNotFilter(request("POST", "/api/v1/auth/register")));
        assertFalse(filter.shouldNotFilter(request("GET", "/public/docs/page")));

        dbSetting("/api/v1/auth/register\n/public/**"); // 管理端保存后的新快照值
        assertTrue(filter.shouldNotFilter(request("POST", "/api/v1/auth/register")));
        assertTrue(filter.shouldNotFilter(request("GET", "/public/docs/page")));

        dbSetting("/public/**"); // 再改一次：注册接口立即重新变为需鉴权
        assertFalse(filter.shouldNotFilter(request("POST", "/api/v1/auth/register")));
        assertTrue(filter.shouldNotFilter(request("GET", "/public/a/b")));
    }

    /** 配置表缺行（表未建 / DB 不可用）时回退到启动配置，且启动配置默认零豁免。 */
    @Test
    void fallsBackToStartupConfigOnlyWhenSettingRowIsMissing() {
        properties.setPermitAllPaths(List.of("/api/v1/auth/register"));
        dbSetting(null);
        assertTrue(filter.shouldNotFilter(request("POST", "/api/v1/auth/register")));

        // 配置表一旦有行，即使为空也以配置表为准，不再被启动兜底偷偷放行
        dbSetting("");
        assertFalse(filter.shouldNotFilter(request("POST", "/api/v1/auth/register")));
    }

    /** 绕过管理端直接往 DB 写 /** 也不会让全站裸奔：非法片段被忽略。 */
    @Test
    void illegalDbValueNeverOpensEverything() {
        dbSetting("/**,/api/v1/users/**");
        assertFalse(filter.shouldNotFilter(request("GET", "/")));
        assertFalse(filter.shouldNotFilter(request("GET", "/api/v1/auth/register")));
    }

    /** CORS 预检不携带 Authorization，属协议级例外；真实业务请求仍全部验证。 */
    @Test
    void optionsPreflightIsAlwaysExempt() {
        dbSetting("/api/v1/auth/register");
        assertTrue(filter.shouldNotFilter(request("OPTIONS", "/api/v1/users/me")));
        assertTrue(filter.shouldNotFilter(request("OPTIONS", "/api/v1/anything")));
        assertFalse(filter.shouldNotFilter(request("GET", "/api/v1/users/me")));
    }

    /** 未带 token 的请求返回既有契约：HTTP 200 + code 40101 + WWW-Authenticate。 */
    @Test
    void unauthenticatedRequestWritesAuthFailedContract() throws Exception {
        dbSetting("/api/v1/auth/register");
        when(provider.authenticate(any(HttpServletRequest.class)))
                .thenThrow(new AuthException("缺失请求头 Authorization: Bearer <access_token>"));
        MockHttpServletRequest req = request("GET", "/api/v1/users/me");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(req, resp, chain);

        assertEquals(200, resp.getStatus());
        assertTrue(resp.getContentAsString().contains("40101"));
        assertEquals("Bearer realm=\"dsh-manager\", error=\"invalid_token\"",
                resp.getHeader("WWW-Authenticate"));
        assertNull(chain.getRequest(), "鉴权失败不能继续放行到业务链");
    }

    /** 豁免路径直接放行，不进入鉴权逻辑。 */
    @Test
    void exemptPathSkipsAuthentication() throws Exception {
        dbSetting("/api/v1/auth/register");
        when(provider.authenticate(any(HttpServletRequest.class)))
                .thenThrow(new AuthException("不应该被调用"));
        MockHttpServletRequest req = request("POST", "/api/v1/auth/register");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(req, resp, chain);

        assertSame(req, chain.getRequest());
    }

    /** 有效 token：写入身份并在请求结束后清理，避免线程复用串号。 */
    @Test
    void validTokenPassesThroughAndClearsContext() throws Exception {
        dbSetting("/api/v1/auth/register");
        OidcPrincipal principal = new OidcPrincipal("u-1", "alice", "Alice", "a@example.com",
                "dsh-manager-console", "openid", System.currentTimeMillis() / 1000L + 3600L);
        when(provider.authenticate(any(HttpServletRequest.class))).thenReturn(principal);
        MockHttpServletRequest req = request("GET", "/api/v1/users/me");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        RequestContextHolder.resetRequestAttributes();

        filter.doFilter(req, resp, chain);

        assertSame(req, chain.getRequest());
        assertNull(req.getAttribute(AuthContext.class.getName() + ".principal"));
        RequestContextHolder.resetRequestAttributes();
    }
}
