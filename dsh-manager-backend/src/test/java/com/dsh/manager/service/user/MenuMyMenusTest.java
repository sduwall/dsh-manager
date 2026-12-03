package com.dsh.manager.service.user;

import com.dsh.manager.domain.vo.MenuVO;
import com.dsh.manager.repository.MenuMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** /menus/mine 的组装规则：角色并集 + 权限过滤 + 一级/二级结构。 */
class MenuMyMenusTest {

    private final MenuMapper mapper = mock(MenuMapper.class);
    private final MenuService service = new MenuService(mapper, mock(AccessGuard.class));

    @AfterEach
    void clearContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    private MenuVO menu(String code, String name, String parent, String path,
                        String route, String permission, int sort) {
        MenuVO vo = new MenuVO();
        vo.setMenuCode(code);
        vo.setMenuName(name);
        vo.setParentCode(parent);
        vo.setMenuPath(path);
        vo.setRoutePath(route);
        vo.setPermissionCode(permission);
        vo.setSortOrder(sort);
        return vo;
    }

    private void login(List<String> roles, List<String> permissions) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        AuthContext.set(request, new OidcPrincipal("sub-1", "admin", "管理员", "",
                "dsh-console", "openid profile", 0L, roles, permissions));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @Test
    void buildsTreeAndPutsStandaloneAuditAtRoot() {
        List<MenuVO> all = List.of(
                menu("resource", "资源分发", null, "resource", null, null, 30),
                menu("models", "模型管理", "resource", "resource/models", "/models", "model:manage", 31),
                menu("audit-logs", "审计日志", null, "audit-logs", "/audit-logs", "audit:log:view", 60));
        when(mapper.listMenus()).thenReturn(all);
        when(mapper.listMenuCodesByRole("ADMIN")).thenReturn(List.of("resource", "audit-logs"));
        login(List.of("ADMIN"), List.of("model:manage", "audit:log:view"));

        List<MenuVO> roots = service.listMyMenus();

        assertThat(roots).extracting(MenuVO::getMenuCode).containsExactly("resource", "audit-logs");
        assertThat(roots.get(0).getChildren()).extracting(MenuVO::getMenuCode).containsExactly("models");
        assertThat(roots.get(1).getRoutePath()).isEqualTo("/audit-logs");
    }

    @Test
    void dropsMenuWhosePermissionUserDoesNotHold() {
        List<MenuVO> all = List.of(
                menu("resource", "资源分发", null, "resource", null, null, 30),
                menu("models", "模型管理", "resource", "resource/models", "/models", "model:manage", 31),
                menu("recipes", "配方管理", "resource", "resource/recipes", "/recipes", null, 33));
        when(mapper.listMenus()).thenReturn(all);
        when(mapper.listMenuCodesByRole("RECIPE_MANAGER")).thenReturn(List.of("resource"));
        login(List.of("RECIPE_MANAGER"), List.of("recipe:manage"));

        List<MenuVO> roots = service.listMyMenus();

        assertThat(roots).hasSize(1);
        assertThat(roots.get(0).getChildren()).extracting(MenuVO::getMenuCode).containsExactly("recipes");
    }
}
