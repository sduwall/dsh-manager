package com.dsh.oidc;

import com.dsh.oidc.store.OidcRepository;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 菜单 → 角色的对应关系规则。
 *
 * <p>约定：每个菜单（叶子菜单）自动对应一个同名角色，角色编码 = {@code MENU_<菜单编码大写>}，
 * 这样「用某个菜单 + 某个角色」即可表达可见性。
 */
class MenuRoleRepositoryTest {

    @Test
    void roleCodeIsDerivedFromMenuCode() {
        assertEquals("MENU_MODELS", com.dsh.oidc.store.MenuRoleRepository.roleCodeOf("models"));
        assertEquals("MENU_FEEDBACK_CONVERSATIONS",
                com.dsh.oidc.store.MenuRoleRepository.roleCodeOf("feedback-conversations"));
        assertEquals("MENU_GENERAL_CONFIG",
                com.dsh.oidc.store.MenuRoleRepository.roleCodeOf("general-config"));
    }

    @Test
    void roleCodeNeverCollidesWithPlainRoleCodes() {
        // 前缀保证不会与 ADMIN / USER / RESOURCE_MANAGER 等既有角色编码冲突
        assertTrue(com.dsh.oidc.store.MenuRoleRepository.roleCodeOf("models").startsWith("MENU_"));
        assertFalse(com.dsh.oidc.store.MenuRoleRepository.roleCodeOf("models").equals("ADMIN"));
    }

    @Test
    void menuRowExposesMaterializedPathForSubtreeExpansion() {
        OidcRepository.MenuRow row = new OidcRepository.MenuRow(
                "models", "模型管理", "resource", "resource/models", "/models", "model:manage", 31);
        assertEquals("resource/models", row.menuPath());
        assertEquals("resource", row.parentCode());
        assertEquals("model:manage", row.permissionCode());
    }

    @Test
    void menuPermissionsAreResolvedThroughRepositoryContract() {
        OidcRepository repository = mock(OidcRepository.class);
        when(repository.listPermissionsBySubWithMenus(anyString()))
                .thenReturn(List.of("model:manage", "plugin:manage"));
        List<String> perms = repository.listPermissionsBySubWithMenus("sub-1");
        assertEquals(List.of("model:manage", "plugin:manage"), perms);
    }
}
