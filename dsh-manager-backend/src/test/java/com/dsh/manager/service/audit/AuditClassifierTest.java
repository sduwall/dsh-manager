package com.dsh.manager.service.audit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 审计归类与脱敏：这两处是纯函数，出错会让整张审计表失去可读性。 */
class AuditClassifierTest {

    @Test
    void moduleComesFromApiPath() {
        assertEquals("plugin", AuditClassifier.module("/api/v1/plugin/abc"));
        assertEquals("workspace-role", AuditClassifier.module("/api/v1/workspace-role/7/members"));
        assertEquals("unknown", AuditClassifier.module("/api/other"));
    }

    @Test
    void actionPrefersSemanticOperations() {
        assertEquals("PUBLISH", AuditClassifier.action("POST", "/api/v1/plugin/7/publish"));
        assertEquals("UNPUBLISH", AuditClassifier.action("POST", "/api/v1/recipe/7/unpublish"));
        assertEquals("UPLOAD", AuditClassifier.action("POST", "/api/v1/plugin/upload"));
        assertEquals("REVIEW", AuditClassifier.action("POST", "/api/v1/compat/fix-request/9/review"));
        assertEquals("UPDATE", AuditClassifier.action("PUT", "/api/v1/workspace/7"));
        assertEquals("DELETE", AuditClassifier.action("DELETE", "/api/v1/recipe/7"));
        assertEquals("CREATE", AuditClassifier.action("POST", "/api/v1/user"));
    }

    @Test
    void labelsAreHumanReadable() {
        assertEquals("插件", AuditClassifier.moduleLabel("plugin"));
        assertEquals("下架", AuditClassifier.actionLabel("UNPUBLISH"));
    }

    @Test
    void maskHidesSecrets() {
        String body = "{\"username\":\"u\",\"password\":\"p@ss\",\"apiKey\":\"ak-123\",\"name\":\"n\"}";
        String masked = AuditFilter.mask(body);
        assertFalse(masked.contains("p@ss"));
        assertFalse(masked.contains("ak-123"));
        assertTrue(masked.contains("\"password\":\"***\""));
        assertTrue(masked.contains("\"name\":\"n\""));
    }
}
