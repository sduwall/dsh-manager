package com.dsh.manager.service.auth;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 放行清单的解析、匹配与保存前校验规则。 */
class AuthPermitPathsTest {

    @Test
    void parsesCommaSemicolonAndNewlineSeparatedPatterns() {
        assertEquals(List.of("/api/v1/auth/register", "/actuator/health", "/public/**"),
                AuthPermitPaths.parse("/api/v1/auth/register, /actuator/health ;\n /public/**"));
    }

    @Test
    void blankMeansZeroExemption() {
        assertEquals(List.of(), AuthPermitPaths.parse(null));
        assertEquals(List.of(), AuthPermitPaths.parse(""));
        assertEquals(List.of(), AuthPermitPaths.parse("  , ; \n"));
        assertFalse(AuthPermitPaths.matches("", "/api/v1/auth/register"));
    }

    @Test
    void antMatchingIsExactAndSupportsWildcards() {
        String raw = "/api/v1/auth/register,/public/**";
        assertTrue(AuthPermitPaths.matches(raw, "/api/v1/auth/register"));
        assertFalse(AuthPermitPaths.matches(raw, "/api/v1/auth/register/extra"));
        assertTrue(AuthPermitPaths.matches(raw, "/public/docs/page"));
        assertFalse(AuthPermitPaths.matches(raw, "/publicity"));
        assertFalse(AuthPermitPaths.matches(raw, "/api/v1/users/me"));
        assertFalse(AuthPermitPaths.matches(raw, null));
    }

    @Test
    void illegalSegmentsAreIgnoredAtRuntime() {
        // 有人绕过管理端直接改库：非法项被丢弃，绝不因此降级为「全部放行」
        List<String> parsed = AuthPermitPaths.parse("/**,/api/v1/auth/register,not-a-path,/a b");
        assertEquals(List.of("/api/v1/auth/register"), parsed);
    }

    @Test
    void validateRejectsGlobalWildcardAndMalformedPaths() {
        for (String bad : List.of("/**", "/*", "/", "/***", "api/v1/auth/register",
                "/a b", "/a?x=1", "/a#frag", "/../etc/passwd", "http://x/a")) {
            assertThrows(IllegalArgumentException.class,
                    () -> AuthPermitPaths.validate(bad), "应当拒绝: " + bad);
        }
    }

    @Test
    void validateAcceptsNormalPatternsAndEmptyValue() {
        AuthPermitPaths.validate("");
        AuthPermitPaths.validate(null);
        AuthPermitPaths.validate("/api/v1/auth/register,/actuator/health");
        AuthPermitPaths.validate("/public/**\n/api/v1/client/**");
    }
}
