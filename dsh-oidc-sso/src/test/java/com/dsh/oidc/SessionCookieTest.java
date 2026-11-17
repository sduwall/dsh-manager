package com.dsh.oidc;

import com.dsh.oidc.config.OidcProperties;
import com.dsh.oidc.web.SsoSessions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 会话 Cookie 的 SameSite 可配置化。
 *
 * <p>生产上管控端与 IdP 可能分属不同主域（真正跨站），此时 Lax Cookie 不会随
 * 跨站 XHR 发出，必须改成 None；而浏览器强制要求 SameSite=None 必须带 Secure，
 * 否则整枚 Cookie 被丢弃，用户表现为「每次都重新登录」。这两点都要锁进测试。
 */
class SessionCookieTest {

    @Test
    void defaultIsLaxWithoutSecure() {
        String cookie = SsoSessions.sessionCookie("sess-1", 3600, false, "Lax");
        assertEquals("dsh_oidc_session=sess-1; Path=/; HttpOnly; SameSite=Lax; Max-Age=3600", cookie);
        assertFalse(cookie.contains("Secure"));
    }

    @Test
    void strictAndLowerCaseArePreserved() {
        assertTrue(SsoSessions.sessionCookie("s", 10, false, "Strict").contains("SameSite=Strict"));
        // 配置值原样输出，浏览器大小写不敏感；这里确认不做隐式改写
        assertTrue(SsoSessions.sessionCookie("s", 10, false, "lax").contains("SameSite=lax"));
    }

    @Test
    void noneAlwaysAddsSecureEvenWhenConfigSaysNo() {
        String cookie = SsoSessions.sessionCookie("sess-1", 3600, false, "None");
        assertTrue(cookie.contains("SameSite=None"));
        assertTrue(cookie.contains("; Secure"), "SameSite=None 必须带 Secure，否则浏览器丢弃 Cookie：" + cookie);
    }

    @Test
    void secureFlagCanBeSetIndependently() {
        assertTrue(SsoSessions.sessionCookie("s", 10, true, "Lax").endsWith("; Secure"));
        assertTrue(SsoSessions.sessionCookie("s", 10, true, "None").contains("; Secure"));
    }

    @Test
    void propertiesAcceptOnlyValidSameSiteValues() {
        OidcProperties properties = new OidcProperties();
        assertEquals("Lax", properties.getSameSite(), "默认必须是 Lax");

        properties.setSameSite("none");
        assertEquals("none", properties.getSameSite());
        properties.setSameSite(" STRICT ");
        assertEquals("STRICT", properties.getSameSite());
        properties.setSameSite(null);
        assertEquals("Lax", properties.getSameSite(), "留空回退默认值");

        assertThrows(IllegalArgumentException.class, () -> properties.setSameSite("bogus"));
    }
}
