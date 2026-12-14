package com.dsh.manager.domain.dto;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AccessRuleTest {

    private ClientAccessContext ctx(String mac, String ip, String user, String tenant, String workspace) {
        return ClientAccessContext.builder()
                .mac(mac).ip(ip).user(user).tenant(tenant).workspace(workspace)
                .build();
    }

    @Test
    void blankRuleAllowsEveryone() {
        assertTrue(AccessRule.parse(null).matches(null));
        assertTrue(AccessRule.parse("").matches(ctx(null, null, null, null, null)));
        assertTrue(AccessRule.parse("   ").matches(ctx("any", "1.2.3.4", "u", "t", "w")));
    }

    @Test
    void malformedJsonAllowsEveryone() {
        assertTrue(AccessRule.parse("{not-json").matches(ctx("aa", "bb", "cc", "dd", "ee")));
    }

    @Test
    void emptyConditionsAllowEveryone() {
        String rule = "{\"logic\":\"AND\",\"conditions\":[]}";
        assertTrue(AccessRule.parse(rule).matches(ctx(null, null, null, null, null)));
    }

    @Test
    void singleDimensionMatchesCaseInsensitiveAndTrim() {
        String rule = "{\"logic\":\"AND\",\"conditions\":["
                + "{\"type\":\"MAC\",\"values\":[\" AA:BB:CC:DD:EE:FF \"]}"
                + "]}";
        AccessRule r = AccessRule.parse(rule);
        assertTrue(r.matches(ctx("aa:bb:cc:dd:ee:ff", null, null, null, null)));
        assertFalse(r.matches(ctx("11:22:33:44:55:66", null, null, null, null)));
        // 客户端未提供该维度 → 不命中
        assertFalse(r.matches(ctx(null, "1.2.3.4", "u", "t", "w")));
    }

    @Test
    void valuesWithinDimensionAreOr() {
        String rule = "{\"logic\":\"AND\",\"conditions\":["
                + "{\"type\":\"USER\",\"values\":[\"zhangsan\",\"lisi\"]}"
                + "]}";
        AccessRule r = AccessRule.parse(rule);
        assertTrue(r.matches(ctx(null, null, "lisi", null, null)));
        assertTrue(r.matches(ctx(null, null, "zhangsan", null, null)));
        assertFalse(r.matches(ctx(null, null, "wangwu", null, null)));
    }

    @Test
    void andLogicRequiresAllDimensions() {
        String rule = "{\"logic\":\"AND\",\"conditions\":["
                + "{\"type\":\"IP\",\"values\":[\"192.168.1.10\"]},"
                + "{\"type\":\"TENANT\",\"values\":[\"tenant-a\"]}"
                + "]}";
        AccessRule r = AccessRule.parse(rule);
        assertTrue(r.matches(ctx(null, "192.168.1.10", null, "tenant-a", null)));
        assertFalse(r.matches(ctx(null, "192.168.1.10", null, "tenant-b", null)));
        assertFalse(r.matches(ctx(null, "10.0.0.1", null, "tenant-a", null)));
    }

    @Test
    void orLogicRequiresAnyDimension() {
        String rule = "{\"logic\":\"OR\",\"conditions\":["
                + "{\"type\":\"WORKSPACE\",\"values\":[\"wall-web\"]},"
                + "{\"type\":\"USER\",\"values\":[\"admin\"]}"
                + "]}";
        AccessRule r = AccessRule.parse(rule);
        assertTrue(r.matches(ctx(null, null, null, null, "wall-web")));
        assertTrue(r.matches(ctx(null, null, "admin", null, "other-ws")));
        assertFalse(r.matches(ctx(null, null, "guest", null, "other-ws")));
    }

    @Test
    void defaultLogicIsAnd() {
        String rule = "{\"conditions\":["
                + "{\"type\":\"USER\",\"values\":[\"u\"]},"
                + "{\"type\":\"IP\",\"values\":[\"1.1.1.1\"]}"
                + "]}";
        AccessRule r = AccessRule.parse(rule);
        assertTrue(r.matches(ctx(null, "1.1.1.1", "u", null, null)));
        assertFalse(r.matches(ctx(null, "2.2.2.2", "u", null, null)));
    }

    @Test
    void invalidTypeAndEmptyValuesAreIgnored() {
        String rule = "{\"logic\":\"AND\",\"conditions\":["
                + "{\"type\":\"UNKNOWN\",\"values\":[\"x\"]},"
                + "{\"type\":\"MAC\",\"values\":[]},"
                + "{\"type\":\"USER\",\"values\":[\"u\"]}"
                + "]}";
        AccessRule r = AccessRule.parse(rule);
        // 只剩 USER 条件，命中即通过
        assertTrue(r.matches(ctx(null, null, "u", null, null)));
        assertFalse(r.matches(ctx(null, null, "other", null, null)));
    }

    @Test
    void toJsonRoundTrip() {
        AccessRule rule = AccessRule.builder().logic("OR").conditions(List.of(
                AccessRule.AccessCondition.builder().type("USER").values(List.of("a", "b")).build()
        )).build();
        String json = AccessRule.toJson(rule);
        AccessRule parsed = AccessRule.parse(json);
        assertEquals("OR", parsed.getLogic());
        assertEquals(1, parsed.getConditions().size());
        assertEquals(List.of("a", "b"), parsed.getConditions().get(0).getValues());
        assertTrue(parsed.matches(ctx(null, null, "b", null, null)));
    }

    @Test
    void recognizedTypes() {
        assertTrue(AccessRule.RecognizedType.isValid("MAC"));
        assertTrue(AccessRule.RecognizedType.isValid("workspace"));
        assertTrue(AccessRule.RecognizedType.isValid(" user "));
        assertTrue(AccessRule.RecognizedType.isValid("group"));
        assertTrue(AccessRule.RecognizedType.isValid("ROLE"));
        assertFalse(AccessRule.RecognizedType.isValid("profile"));
        assertFalse(AccessRule.RecognizedType.isValid(null));
    }

    // ===== 指定用户组 / 角色 / 用户可用（默认不限制）=====

    private ClientAccessContext identity(String sub, String username, List<String> groups, List<String> roles) {
        return ClientAccessContext.builder()
                .sub(sub).username(username).groups(groups).roles(roles)
                .build();
    }

    @Test
    void groupDimensionUsesServerResolvedGroups() {
        String rule = "{\"logic\":\"AND\",\"conditions\":["
                + "{\"type\":\"GROUP\",\"values\":[\"rd-team\",\"ops-team\"]}"
                + "]}";
        AccessRule r = AccessRule.parse(rule);
        assertTrue(r.matches(identity("s1", "u1", List.of("OPS-TEAM"), List.of())));
        assertFalse(r.matches(identity("s2", "u2", List.of("design-team"), List.of())));
        // 未解析出分组 / 未登录 → 不命中，不会误放开
        assertFalse(r.matches(identity("s3", "u3", List.of(), List.of())));
        assertFalse(r.matches(ctx("aa", "1.1.1.1", "u", "t", "w")));
    }

    @Test
    void roleDimensionUsesTokenRoles() {
        String rule = "{\"logic\":\"AND\",\"conditions\":["
                + "{\"type\":\"ROLE\",\"values\":[\"RESOURCE_MANAGER\"]}"
                + "]}";
        AccessRule r = AccessRule.parse(rule);
        assertTrue(r.matches(identity("s1", "u1", List.of(), List.of("resource_manager"))));
        assertFalse(r.matches(identity("s2", "u2", List.of(), List.of("USER"))));
    }

    @Test
    void groupOrRoleConfiguredTogetherFollowsLogic() {
        String orRule = "{\"logic\":\"OR\",\"conditions\":["
                + "{\"type\":\"GROUP\",\"values\":[\"rd-team\"]},"
                + "{\"type\":\"USER\",\"values\":[\"zhangsan\"]}"
                + "]}";
        AccessRule r = AccessRule.parse(orRule);
        assertTrue(r.matches(identity("s1", "anyone", List.of("rd-team"), List.of())));
        assertTrue(r.matches(identity("s2", "zhangsan", List.of(), List.of())));
        assertFalse(r.matches(identity("s3", "lisi", List.of("design"), List.of())));

        String andRule = "{\"logic\":\"AND\",\"conditions\":["
                + "{\"type\":\"GROUP\",\"values\":[\"rd-team\"]},"
                + "{\"type\":\"ROLE\",\"values\":[\"ADMIN\"]}"
                + "]}";
        AccessRule and = AccessRule.parse(andRule);
        assertTrue(and.matches(identity("s1", "u", List.of("rd-team"), List.of("ADMIN"))));
        assertFalse(and.matches(identity("s2", "u", List.of("rd-team"), List.of("USER"))));
    }

    @Test
    void userDimensionAcceptsSubAndTokenUsername() {
        String rule = "{\"logic\":\"AND\",\"conditions\":["
                + "{\"type\":\"USER\",\"values\":[\"zhangsan\",\"sub-123\"]}"
                + "]}";
        AccessRule r = AccessRule.parse(rule);
        // token 用户名命中
        assertTrue(r.matches(identity("unknown", "zhangsan", List.of(), List.of())));
        // sub 命中（用户名改过也不影响）
        assertTrue(r.matches(identity("sub-123", "renamed", List.of(), List.of())));
        assertFalse(r.matches(identity("sub-999", "lisi", List.of(), List.of())));
    }

    @Test
    void noConditionsMeansUnrestrictedEvenWithIdentity() {
        assertTrue(AccessRule.parse("").matches(identity("s", "u", List.of(), List.of())));
        assertTrue(AccessRule.parse("{\"logic\":\"AND\",\"conditions\":[]}")
                .matches(identity(null, null, null, null)));
    }
}
