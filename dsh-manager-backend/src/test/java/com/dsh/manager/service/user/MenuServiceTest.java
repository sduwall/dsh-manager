package com.dsh.manager.service.user;

import com.dsh.manager.domain.vo.MenuVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.repository.MenuMapper;
import com.dsh.manager.service.auth.AccessGuard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 菜单树与「角色 ↔ 菜单」关联。
 *
 * <p>重点锁住继承方向（有方向，不能反）：
 * <ul>
 *   <li>关联父菜单 ⇒ 可见其全部后代菜单；</li>
 *   <li>只关联子菜单 ⇒ 仅可见该子菜单，看不到同级其他菜单。</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
class MenuServiceTest {

    @Mock
    private MenuMapper menuMapper;
    @Mock
    private AccessGuard accessGuard;

    @InjectMocks
    private MenuService service;

    private static MenuVO menu(String code, String name, String parent, String path, String permission) {
        MenuVO vo = new MenuVO();
        vo.setMenuCode(code);
        vo.setMenuName(name);
        vo.setParentCode(parent);
        vo.setMenuPath(path);
        vo.setPermissionCode(permission);
        return vo;
    }

    /** 与 schema.sql 种子一致的菜单树。 */
    private List<MenuVO> menus() {
        return List.of(
                menu("monitor", "运行监控", null, "monitor", null),
                menu("online", "实时在线监控", "monitor", "monitor/online", null),
                menu("centrifugo", "实时通道运维", "monitor", "monitor/centrifugo", "centrifugo:monitor"),
                menu("resource", "资源分发", null, "resource", null),
                menu("models", "模型管理", "resource", "resource/models", "model:manage"),
                menu("plugins", "插件市场管理", "resource", "resource/plugins", "plugin:manage"),
                menu("recipes", "配方管理", "resource", "resource/recipes", "recipe:manage"));
    }

    @Test
    void parentMenuGrantsAllDescendants() {
        when(menuMapper.listMenuCodesByRole("X")).thenReturn(List.of("resource"));
        when(menuMapper.listMenus()).thenReturn(menus());

        Set<String> visible = service.expandVisibleMenus("X");

        assertTrue(visible.contains("resource"));
        assertTrue(visible.contains("models"));
        assertTrue(visible.contains("plugins"));
        assertTrue(visible.contains("recipes"));
    }

    @Test
    void childMenuDoesNotLeakSiblings() {
        when(menuMapper.listMenuCodesByRole("X")).thenReturn(List.of("models"));
        when(menuMapper.listMenus()).thenReturn(menus());

        Set<String> visible = service.expandVisibleMenus("X");

        assertTrue(visible.contains("models"));
        // 只关联子菜单时看不到同级其他菜单，也看不到父分组
        assertFalse(visible.contains("plugins"));
        assertFalse(visible.contains("recipes"));
        assertFalse(visible.contains("resource"));
    }

    @Test
    void grandChildOnlyGrantsItsOwnSubtree() {
        when(menuMapper.listMenuCodesByRole("X")).thenReturn(List.of("centrifugo"));
        when(menuMapper.listMenus()).thenReturn(menus());

        Set<String> visible = service.expandVisibleMenus("X");

        assertEquals(Set.of("centrifugo"), visible);
    }

    @Test
    void emptyAssociationGrantsNothing() {
        when(menuMapper.listMenuCodesByRole("X")).thenReturn(List.of());

        assertTrue(service.expandVisibleMenus("X").isEmpty());
    }

    @Test
    void visiblePermissionsCollectLeafPermissionPointsOnly() {
        when(menuMapper.listMenuCodesByRole("X")).thenReturn(List.of("resource"));
        when(menuMapper.listMenus()).thenReturn(menus());

        Set<String> permissions = service.expandVisiblePermissions("X");

        // 分组本身没有权限点，只有叶子菜单贡献
        assertEquals(Set.of("model:manage", "plugin:manage", "recipe:manage"), permissions);
    }

    @Test
    void setRoleMenusRejectsUnknownMenu() {
        when(menuMapper.countMenu("nope")).thenReturn(0L);

        assertThrows(BizException.class, () -> service.setRoleMenus("X", List.of("nope")));
        verify(menuMapper, never()).deleteRoleMenus(anyString());
    }

    @Test
    void setRoleMenusReplacesPreviousAssociation() {
        when(menuMapper.countMenu("models")).thenReturn(1L);
        when(menuMapper.countMenu("plugins")).thenReturn(1L);

        service.setRoleMenus("X", List.of("models", "plugins"));

        verify(menuMapper).deleteRoleMenus("X");
        ArgumentCaptor<String> role = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(menuMapper, org.mockito.Mockito.times(2)).insertRoleMenu(role.capture(), code.capture());
        assertEquals(List.of("X", "X"), role.getAllValues());
        assertEquals(List.of("models", "plugins"), code.getAllValues());
    }

    @Test
    void listMenusAttachesDirectlyAssociatedRoles() {
        when(menuMapper.listMenus()).thenReturn(menus());
        when(menuMapper.listRoleCodesByMenu(anyString())).thenReturn(List.of());

        List<MenuVO> result = service.listMenus();

        MenuVO models = result.stream().filter(m -> "models".equals(m.getMenuCode())).findFirst().orElseThrow();
        assertEquals(List.of(), models.getRoleCodes());
    }

    @Test
    void listMenusKeepsRoleAssociationOfEachMenu() {
        when(menuMapper.listMenus()).thenReturn(menus());
        when(menuMapper.listRoleCodesByMenu(anyString())).thenReturn(List.of());
        when(menuMapper.listRoleCodesByMenu("models")).thenReturn(List.of("MENU_MODELS"));
        when(menuMapper.listRoleCodesByMenu("plugins")).thenReturn(List.of("MENU_PLUGINS"));

        List<MenuVO> result = service.listMenus();

        MenuVO models = result.stream().filter(m -> "models".equals(m.getMenuCode())).findFirst().orElseThrow();
        MenuVO plugins = result.stream().filter(m -> "plugins".equals(m.getMenuCode())).findFirst().orElseThrow();
        assertEquals(List.of("MENU_MODELS"), models.getRoleCodes());
        assertEquals(List.of("MENU_PLUGINS"), plugins.getRoleCodes());
    }
}
