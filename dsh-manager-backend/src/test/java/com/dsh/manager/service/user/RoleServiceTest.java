package com.dsh.manager.service.user;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.dto.PermissionQueryCondition;
import com.dsh.manager.domain.dto.RoleQueryCondition;
import com.dsh.manager.domain.dto.RoleRecipeGrantRequest;
import com.dsh.manager.domain.entity.Recipe;
import com.dsh.manager.domain.entity.RecipeGrant;
import com.dsh.manager.domain.vo.PermissionVO;
import com.dsh.manager.domain.vo.RoleRecipeGrantVO;
import com.dsh.manager.domain.vo.RoleVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.MenuMapper;
import com.dsh.manager.repository.RecipeGrantMapper;
import com.dsh.manager.repository.RecipeMapper;
import com.dsh.manager.repository.RoleMapper;
import com.dsh.manager.service.auth.AccessGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * 角色 / 权限点分页：确认分页参数真的下推到 SQL（而不是查全量后前端切片），
 * 并确认分页行仍然补齐权限点、用户数、关联菜单。
 */
class RoleServiceTest {

    private RoleMapper roleMapper;
    private MenuMapper menuMapper;
    private MenuService menuService;
    private AccessGuard accessGuard;
    private RecipeMapper recipeMapper;
    private RecipeGrantMapper recipeGrantMapper;
    private RoleService service;

    @BeforeEach
    void setUp() {
        roleMapper = mock(RoleMapper.class);
        menuMapper = mock(MenuMapper.class);
        menuService = mock(MenuService.class);
        accessGuard = mock(AccessGuard.class);
        recipeMapper = mock(RecipeMapper.class);
        recipeGrantMapper = mock(RecipeGrantMapper.class);
        service = new RoleService(roleMapper, menuMapper, menuService, accessGuard,
                recipeMapper, recipeGrantMapper);
    }

    @Test
    void pageRolesPushesOffsetToSqlAndFillsRowDetails() {
        RoleVO row = new RoleVO();
        row.setRoleCode("ADMIN");
        when(roleMapper.selectRolesPage("admin", 1, 10, 10)).thenReturn(List.of(row));
        when(roleMapper.countRolesPage("admin", 1)).thenReturn(24L);
        when(roleMapper.listPermissionsOfRole("ADMIN")).thenReturn(List.of("role:manage"));
        when(roleMapper.countUsers("ADMIN")).thenReturn(3L);
        when(menuMapper.listMenuCodesByRole("ADMIN")).thenReturn(List.of("users"));

        RoleQueryCondition cond = new RoleQueryCondition();
        cond.setKeyword(" admin ");
        cond.setBuiltin(true);
        cond.setPage(2);
        cond.setSize(10);

        PageResult<RoleVO> result = service.pageRoles(cond);

        assertEquals(24L, result.getTotal());
        assertEquals(2, result.getPage());
        assertEquals(10, result.getSize());
        assertEquals(1, result.getList().size());
        RoleVO vo = result.getList().get(0);
        assertEquals(List.of("role:manage"), vo.getPermissions());
        assertEquals(3L, vo.getUserCount());
        assertEquals(List.of("users"), vo.getMenus());
        verify(roleMapper).selectRolesPage("admin", 1, 10, 10);
        verify(roleMapper).countRolesPage("admin", 1);
        // 不再查询全量角色表，否则分页形同虚设
        verify(roleMapper, never()).listRoles();
    }

    @Test
    void pageRolesRejectsSizeAboveLimitBeforeQuerying() {
        RoleQueryCondition cond = new RoleQueryCondition();
        cond.setSize(500);

        assertThrows(ParamValidateException.class, () -> service.pageRoles(cond));
        verify(roleMapper, never()).selectRolesPage(anyString(), anyInt(), anyInt(), anyInt());
    }

    @Test
    void pagePermissionsPushesKeywordAndOffsetToSql() {
        PermissionVO row = new PermissionVO();
        row.setPermissionCode("role:list");
        when(roleMapper.selectPermissionsPage("role", 0, 10)).thenReturn(List.of(row));
        when(roleMapper.countPermissionsPage("role")).thenReturn(3L);
        when(roleMapper.listRolesOfPermission("role:list")).thenReturn(List.of("ADMIN"));

        PermissionQueryCondition cond = new PermissionQueryCondition();
        cond.setKeyword("role");

        PageResult<PermissionVO> result = service.pagePermissions(cond);

        assertEquals(3L, result.getTotal());
        assertEquals(1, result.getPage());
        assertEquals(10, result.getSize());
        assertEquals(List.of("ADMIN"), result.getList().get(0).getRoles());
        verify(roleMapper).selectPermissionsPage("role", 0, 10);
        verify(roleMapper, never()).listPermissions();
    }

    @Test
    void listRecipeGrantsReturnsAllRecipesWithRolePermission() {
        when(roleMapper.countRole("RECIPE_MANAGER")).thenReturn(1L);
        when(recipeMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(recipe(1L, "web-workbench", "wall-web"),
                        recipe(2L, "agent-team", "wall-agent")));
        when(recipeGrantMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(grant(1L, RecipeGrant.PERM_MANAGE)));

        List<RoleRecipeGrantVO> rows = service.listRecipeGrants("RECIPE_MANAGER");

        // 未授权的配方也要返回，前端才能在同一张表里勾选新增授权
        assertEquals(2, rows.size());
        assertEquals(RecipeGrant.PERM_MANAGE, rows.get(0).getPermission());
        assertNull(rows.get(1).getPermission());
        assertEquals("wall-web", rows.get(0).getSuggestedProfile());
        verify(accessGuard).requireConsole("role:list");
    }

    @Test
    void setRecipeGrantsReplacesOnlyRoleRowsAndManageWins() {
        when(roleMapper.countRole("RECIPE_MANAGER")).thenReturn(1L);
        when(recipeMapper.selectCount(any(QueryWrapper.class))).thenReturn(3L);
        RoleRecipeGrantRequest req = new RoleRecipeGrantRequest();
        req.setManageRecipeIds(List.of(1L, 2L));
        req.setUseRecipeIds(List.of(2L, 3L));

        service.setRecipeGrants("RECIPE_MANAGER", req);

        // 只删该角色的行，不整表覆盖：用户级授权与其它角色由配方页各自维护
        verify(recipeGrantMapper).delete(any(QueryWrapper.class));
        ArgumentCaptor<RecipeGrant> captor = ArgumentCaptor.forClass(RecipeGrant.class);
        verify(recipeGrantMapper, times(3)).insert(captor.capture());
        List<RecipeGrant> rows = captor.getAllValues();
        assertEquals(2L, rows.stream().filter(g -> RecipeGrant.PERM_MANAGE.equals(g.getPermission())).count());
        assertEquals(1L, rows.stream().filter(g -> RecipeGrant.PERM_USE.equals(g.getPermission())).count());
        assertTrue(rows.stream().noneMatch(g -> RecipeGrant.PERM_USE.equals(g.getPermission())
                && Long.valueOf(2L).equals(g.getRecipeId())));
        assertTrue(rows.stream().allMatch(g -> RecipeGrant.TYPE_ROLE.equals(g.getPrincipalType())
                && "RECIPE_MANAGER".equals(g.getPrincipalId())));
        verify(accessGuard).requireConsole("role:manage");
    }

    @Test
    void setRecipeGrantsRejectsUnknownRecipeId() {
        when(roleMapper.countRole("RECIPE_MANAGER")).thenReturn(1L);
        when(recipeMapper.selectCount(any(QueryWrapper.class))).thenReturn(1L);
        RoleRecipeGrantRequest req = new RoleRecipeGrantRequest();
        req.setManageRecipeIds(List.of(1L, 99L));

        BizException ex = assertThrows(BizException.class, () -> service.setRecipeGrants("RECIPE_MANAGER", req));

        assertTrue(ex.getMessage().contains("99"));
        verify(recipeGrantMapper, never()).insert(any(RecipeGrant.class));
    }

    @Test
    void deleteRoleClearsItsRecipeGrants() {
        when(roleMapper.countRole("AUDITOR")).thenReturn(1L);
        when(roleMapper.selectBuiltin("AUDITOR")).thenReturn(0);
        when(roleMapper.countUsers("AUDITOR")).thenReturn(0L);

        service.deleteRole("AUDITOR");

        verify(menuMapper).deleteRoleMenus("AUDITOR");
        // 角色删掉后残留的配方授权行会让配方页下拉里出现已不存在的角色
        verify(recipeGrantMapper).delete(any(QueryWrapper.class));
    }

    private static Recipe recipe(Long id, String code, String suggestedProfile) {
        Recipe recipe = new Recipe();
        recipe.setId(id);
        recipe.setRecipeCode(code);
        recipe.setTitleZh(code);
        recipe.setSuggestedProfile(suggestedProfile);
        return recipe;
    }

    private static RecipeGrant grant(Long recipeId, String permission) {
        RecipeGrant grant = new RecipeGrant();
        grant.setRecipeId(recipeId);
        grant.setPrincipalType(RecipeGrant.TYPE_ROLE);
        grant.setPrincipalId("RECIPE_MANAGER");
        grant.setPermission(permission);
        return grant;
    }
}
