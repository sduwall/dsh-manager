package com.dsh.manager.service.recipe;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.RecipeRequest;
import com.dsh.manager.domain.entity.ProfileAsset;
import com.dsh.manager.domain.entity.Recipe;
import com.dsh.manager.domain.entity.RecipeGrant;
import com.dsh.manager.domain.vo.RecipeOptionsVO;
import com.dsh.manager.domain.vo.RecipeVO;
import com.dsh.manager.exception.AccessDeniedException;
import com.dsh.manager.repository.RecipeGrantMapper;
import com.dsh.manager.repository.RecipeMapper;
import com.dsh.manager.repository.RoleMapper;
import com.dsh.manager.repository.UserMapper;
import com.dsh.manager.service.asset.CapabilityCatalogLookup;
import com.dsh.manager.service.asset.ProfileAssetService;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 配方广场服务单测：客户端只读上架、管理列表权限、包清单落引用行、唯一码校验。
 */
@ExtendWith(MockitoExtension.class)
class RecipeServiceTest {

    @Mock
    private RecipeMapper recipeMapper;
    @Mock
    private AccessGuard accessGuard;
    @Mock
    private ProfileAssetService profileAssetService;
    @Mock
    private CapabilityCatalogLookup catalogLookup;
    @Mock
    private RecipeGrantMapper recipeGrantMapper;
    @Mock
    private ProfileAccessResolver profileAccessResolver;
    @Mock
    private RoleMapper roleMapper;
    @Mock
    private UserMapper userMapper;

    @InjectMocks
    private RecipeService recipeService;

    @Test
    void listPublishedFiltersStatusAndSorts() {
        Recipe a = recipe("web-workbench", 1, 10);
        Recipe b = recipe("agent-team", 1, 20);
        when(recipeMapper.selectList(any(QueryWrapper.class))).thenReturn(Arrays.asList(a, b));
        when(profileAssetService.grouped(eq(ProfileAsset.OWNER_RECIPE), any()))
                .thenReturn(Map.of(1L, pluginRowsWithUntyped()));

        List<RecipeVO> list = recipeService.listPublished();

        assertEquals(2, list.size());
        assertEquals("web-workbench", list.get(0).getRecipeCode());
        assertEquals(Arrays.asList("@scope/base@1.0.0", "@scope/web@1.0.0"), list.get(0).getPlugins());
        assertTrue(list.get(0).getSkills().isEmpty());
        // 客户端只读路径不需要管理权限
        verify(accessGuard, never()).requireConsole(anyString());
    }

    @Test
    void listAllRequiresConsolePermission() {
        when(recipeMapper.selectList(any(QueryWrapper.class))).thenReturn(Collections.emptyList());

        recipeService.listAll();

        verify(accessGuard).requireConsole("recipe:manage");
    }

    @Test
    void saveStoresPluginSpecsAndRequiresPermission() {
        RecipeRequest req = new RecipeRequest();
        req.setRecipeCode("new-recipe");
        req.setTitleZh("新配方");
        req.setTitleEn("New Recipe");
        req.setSuggestedProfile("wall-new");
        req.setPlugins(Arrays.asList(" @scope/a@1.0.0 ", " ", "@scope/b@2.0.0"));
        when(recipeMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        when(recipeMapper.insert(any(Recipe.class))).thenReturn(1);
        when(recipeMapper.selectById(any())).thenAnswer(inv -> recipe("new-recipe", 1, 0));

        recipeService.save(req);

        ArgumentCaptor<Recipe> captor = ArgumentCaptor.forClass(Recipe.class);
        verify(recipeMapper).insert(captor.capture());
        assertEquals("wall-new", captor.getValue().getSuggestedProfile());
        // 一行一规格：去空、保留顺序、解析不到目录记 MANUAL
        ArgumentCaptor<List<ProfileAsset>> assets = ArgumentCaptor.forClass(List.class);
        verify(profileAssetService).replace(eq(ProfileAsset.OWNER_RECIPE), any(), assets.capture());
        List<ProfileAsset> rows = assets.getValue();
        assertEquals(List.of("@scope/a@1.0.0", "@scope/b@2.0.0"),
                rows.stream().map(ProfileAsset::getSpec).toList());
        assertTrue(rows.stream().allMatch(a -> ProfileAsset.CAP_PLUGIN.equals(a.getCapType())));
        assertTrue(rows.stream().allMatch(a -> ProfileAsset.SOURCE_MANUAL.equals(a.getSource())));
        verify(accessGuard).requireConsole("recipe:manage");
    }

    @Test
    void saveResolvesKnownPluginToCatalog() {
        RecipeRequest req = new RecipeRequest();
        req.setRecipeCode("known");
        req.setTitleZh("已知包");
        req.setTitleEn("Known");
        req.setSuggestedProfile("wall-known");
        req.setPlugins(List.of("@deepseek-ai/dsh-base@0.2.0-rc.2"));
        when(recipeMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        when(recipeMapper.insert(any(Recipe.class))).thenReturn(1);
        when(recipeMapper.selectById(any())).thenAnswer(inv -> recipe("known", 1, 0));
        when(catalogLookup.resolveSpec("PLUGIN", "@deepseek-ai/dsh-base@0.2.0-rc.2"))
                .thenReturn(new CapabilityCatalogLookup.Resolved("PLUGIN", "dsh-base", "dsh-base"));

        recipeService.save(req);

        ArgumentCaptor<List<ProfileAsset>> assets = ArgumentCaptor.forClass(List.class);
        verify(profileAssetService).replace(eq(ProfileAsset.OWNER_RECIPE), any(), assets.capture());
        ProfileAsset row = assets.getValue().get(0);
        assertEquals("PLUGIN", row.getCapType());
        assertEquals("dsh-base", row.getCapCode());
        assertEquals("dsh-base", row.getEntryId());
        assertEquals(ProfileAsset.SOURCE_PICKED, row.getSource());
    }

    @Test
    void saveKeepsPluginsAndSkillsSeparate() {
        RecipeRequest req = new RecipeRequest();
        req.setRecipeCode("split");
        req.setTitleZh("分开");
        req.setTitleEn("Split");
        req.setSuggestedProfile("wall-split");
        req.setPlugins(List.of("@scope/plugin@1.0.0"));
        req.setSkills(List.of("@scope/skill@1.0.0"));
        when(recipeMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        when(recipeMapper.insert(any(Recipe.class))).thenReturn(1);
        when(recipeMapper.selectById(any())).thenAnswer(inv -> recipe("split", 1, 0));
        // 类型限定解析：插件只在插件表找，技能只在技能表找
        when(catalogLookup.resolveSpec("PLUGIN", "@scope/plugin@1.0.0"))
                .thenReturn(new CapabilityCatalogLookup.Resolved("PLUGIN", "dsh-plugin", "plugin-entry"));
        when(catalogLookup.resolveSpec("SKILL", "@scope/skill@1.0.0"))
                .thenReturn(new CapabilityCatalogLookup.Resolved("SKILL", "dsh-skill", "skill-entry"));

        recipeService.save(req);

        ArgumentCaptor<List<ProfileAsset>> assets = ArgumentCaptor.forClass(List.class);
        verify(profileAssetService).replace(eq(ProfileAsset.OWNER_RECIPE), any(), assets.capture());
        List<ProfileAsset> rows = assets.getValue();
        assertEquals(2, rows.size());
        assertEquals(ProfileAsset.CAP_PLUGIN, rows.get(0).getCapType());
        assertEquals("plugin-entry", rows.get(0).getEntryId());
        assertEquals(ProfileAsset.CAP_SKILL, rows.get(1).getCapType());
        assertEquals("skill-entry", rows.get(1).getEntryId());
        // 插件、技能各只查自己的目录：共两次类型限定解析，不存在模糊匹配
        verify(catalogLookup, times(2)).resolveSpec(anyString(), anyString());
    }

    @Test
    void saveRejectsDuplicateCode() {
        RecipeRequest req = new RecipeRequest();
        req.setRecipeCode("dup");
        req.setTitleZh("重复");
        req.setTitleEn("Dup");
        req.setSuggestedProfile("wall-dup");
        when(recipeMapper.selectCount(any(QueryWrapper.class))).thenReturn(1L);

        assertThrows(com.dsh.manager.exception.BizException.class, () -> recipeService.save(req));
        verify(recipeMapper, never()).insert(any(Recipe.class));
    }

    @Test
    void voWithoutAssetsReturnsEmptyLists() {
        RecipeVO vo = RecipeVO.from(recipe("empty", 1, 0));
        vo.applyAssets(Collections.emptyList());

        assertTrue(vo.getPlugins().isEmpty());
        assertTrue(vo.getSkills().isEmpty());
    }

    @Test
    void voSplitsPluginsAndSkills() {
        RecipeVO vo = RecipeVO.from(recipe("ok", 1, 0));
        vo.applyAssets(List.of(
                ProfileAsset.of(ProfileAsset.OWNER_RECIPE, 1L, ProfileAsset.CAP_PLUGIN, "@scope/base@1.0.0",
                        "", "", ProfileAsset.SOURCE_MANUAL, 0),
                ProfileAsset.of(ProfileAsset.OWNER_RECIPE, 1L, ProfileAsset.CAP_SKILL, "@scope/skill@1.0.0",
                        "", "", ProfileAsset.SOURCE_MANUAL, 1)));

        assertEquals(List.of("@scope/base@1.0.0"), vo.getPlugins());
        assertEquals(List.of("@scope/skill@1.0.0"), vo.getSkills());
    }

    @Test
    void voTreatsUntypedLegacyRowsAsPlugins() {
        // 迁移后遗留 cap_type 为空的历史规格一律归到插件侧
        RecipeVO vo = RecipeVO.from(recipe("legacy", 1, 0));
        vo.applyAssets(pluginRowsWithUntyped());
        assertEquals(2, vo.getPlugins().size());
        assertTrue(vo.getSkills().isEmpty());
    }

    // ===================== 授权 =====================

    @Test
    void clientListHidesRecipeWithoutAnyUseRight() {
        when(recipeMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(recipe("res", 1, 10)));
        when(profileAssetService.grouped(eq(ProfileAsset.OWNER_RECIPE), any())).thenReturn(Map.of());
        when(profileAccessResolver.resolve(any())).thenReturn(ProfileAccess.none());

        List<RecipeVO> list = recipeService.listPublished(normalUser());

        assertTrue(list.isEmpty(), "无授权、profile 下也没工作台权限的用户不应看到配方");
    }

    @Test
    void clientListKeepsRecipeInheritedFromProfileWorkspace() {
        when(recipeMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(recipe("res", 1, 10)));
        when(profileAssetService.grouped(eq(ProfileAsset.OWNER_RECIPE), any())).thenReturn(Map.of());
        // recipe("res") 的建议 profile 是 wall-res：对该 profile 的工作台有使用权即默认可用
        when(profileAccessResolver.resolve(any()))
                .thenReturn(ProfileAccess.of(false, false, Set.of(), Set.of("wall-res")));

        List<RecipeVO> list = recipeService.listPublished(normalUser());

        assertEquals(1, list.size());
        assertEquals("res", list.get(0).getRecipeCode());
    }

    @Test
    void clientListKeepsRecipeWithExplicitGrant() {
        RecipeGrant useGrant = grant(1L, RecipeGrant.TYPE_USER, "u-wall", RecipeGrant.PERM_USE);
        when(recipeMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(recipe("res", 1, 10)));
        when(profileAssetService.grouped(eq(ProfileAsset.OWNER_RECIPE), any())).thenReturn(Map.of());
        when(recipeGrantMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(useGrant));
        when(profileAccessResolver.resolve(any())).thenReturn(ProfileAccess.none());

        List<RecipeVO> list = recipeService.listPublished(normalUser());

        assertEquals(1, list.size());
    }

    @Test
    void clientListKeepsRecipeWithRoleUseGrant() {
        // 角色侧授的 USE 行同样生效：客户端目录只认「使用」，不要求管理
        RecipeGrant roleUse = grant(1L, RecipeGrant.TYPE_ROLE, "WALL_TEAM", RecipeGrant.PERM_USE);
        when(recipeMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(recipe("res", 1, 10)));
        when(profileAssetService.grouped(eq(ProfileAsset.OWNER_RECIPE), any())).thenReturn(Map.of());
        when(recipeGrantMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(roleUse));
        when(profileAccessResolver.resolve(any())).thenReturn(ProfileAccess.none());

        OidcPrincipal team = new OidcPrincipal("u-team", "team", "Team", "", "desk", "", 0L,
                List.of("WALL_TEAM"), List.of());

        List<RecipeVO> list = recipeService.listPublished(team);

        assertEquals(1, list.size(), "只有使用权的角色成员也应该在客户端看到该配方");
    }

    @Test
    void clientListShowsAllWhenGlobalUsePermission() {
        when(recipeMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(recipe("res", 1, 10)));
        when(profileAssetService.grouped(eq(ProfileAsset.OWNER_RECIPE), any())).thenReturn(Map.of());
        when(profileAccessResolver.resolve(any()))
                .thenReturn(ProfileAccess.of(false, true, Set.of(), Set.of()));

        List<RecipeVO> list = recipeService.listPublished(
                new OidcPrincipal("u-any", "any", "Any", "", "desk", "", 0L,
                        List.of(), List.of(Permission.RECIPE_USE)));

        assertEquals(1, list.size());
    }

    @Test
    void consoleListFiltersByGrantAndEchoesPrincipals() {
        RecipeGrant manageGrant = grant(1L, RecipeGrant.TYPE_ROLE, "OPS", RecipeGrant.PERM_MANAGE);
        Recipe other = recipe("other", 1, 20);
        other.setId(2L);
        when(accessGuard.isConsoleClient(any())).thenReturn(true);
        when(recipeMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(recipe("res", 1, 10), other));
        when(profileAssetService.grouped(eq(ProfileAsset.OWNER_RECIPE), any())).thenReturn(Map.of());
        when(recipeGrantMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(manageGrant));
        when(profileAccessResolver.resolve(any())).thenReturn(ProfileAccess.none());

        OidcPrincipal ops = new OidcPrincipal("u-ops", "ops", "Ops", "", "console", "", 0L,
                List.of("OPS"), List.of());

        List<RecipeVO> list = recipeService.listForConsole(ops);

        assertEquals(1, list.size(), "只有拿到 MANAGE 授权的那条配方可见");
        assertEquals("res", list.get(0).getRecipeCode());
        assertTrue(list.get(0).getCanManage());
        assertTrue(list.get(0).getCanUse());
        assertEquals(List.of("OPS"), list.get(0).getManageRoles());
    }

    @Test
    void saveRejectsEditWithoutManageRight() {
        Recipe existing = recipe("locked", 1, 10);
        when(accessGuard.isConsoleClient(any())).thenReturn(true);
        when(recipeMapper.selectById(any())).thenReturn(existing);
        when(recipeGrantMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of());
        when(profileAccessResolver.resolve(any())).thenReturn(ProfileAccess.none());

        RecipeRequest req = editRequest(existing.getId());

        assertThrows(AccessDeniedException.class, () -> recipeService.save(req, normalUser()));
        verify(recipeMapper, never()).updateById(any(Recipe.class));
    }

    @Test
    void saveAllowsEditInheritedFromProfileManage() {
        Recipe existing = recipe("locked", 1, 10);
        when(accessGuard.isConsoleClient(any())).thenReturn(true);
        when(recipeMapper.selectById(any())).thenReturn(existing);
        when(recipeGrantMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of());
        // 比对配方建议 profile 下的工作台有管理权 → 继承为配方管理权
        when(profileAccessResolver.resolve(any()))
                .thenReturn(ProfileAccess.of(false, false, Set.of("wall-locked"), Set.of("wall-locked")));

        recipeService.save(editRequest(existing.getId()), normalUser());

        verify(profileAssetService).replace(eq(ProfileAsset.OWNER_RECIPE), any(), any());
        verify(recipeMapper, never()).insert(any(Recipe.class));
    }

    @Test
    void saveStoresGrantRowsAndClearsOldOnes() {
        RecipeRequest req = new RecipeRequest();
        req.setRecipeCode("granted");
        req.setTitleZh("授权");
        req.setTitleEn("Granted");
        req.setSuggestedProfile("wall-granted");
        req.setManageRoles(List.of("OPS", "OPS"));
        req.setUseUsers(List.of("u-1", " "));
        when(recipeMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        when(recipeMapper.insert(any(Recipe.class))).thenReturn(1);
        when(recipeMapper.selectById(any())).thenAnswer(inv -> recipe("granted", 1, 0));

        recipeService.save(req);

        verify(recipeGrantMapper).delete(any(QueryWrapper.class));
        ArgumentCaptor<RecipeGrant> captor = ArgumentCaptor.forClass(RecipeGrant.class);
        verify(recipeGrantMapper, times(2)).insert(captor.capture());
        List<RecipeGrant> rows = captor.getAllValues();
        assertEquals(RecipeGrant.TYPE_ROLE, rows.get(0).getPrincipalType());
        assertEquals("OPS", rows.get(0).getPrincipalId());
        assertEquals(RecipeGrant.PERM_MANAGE, rows.get(0).getPermission());
        assertEquals(RecipeGrant.TYPE_USER, rows.get(1).getPrincipalType());
        assertEquals("u-1", rows.get(1).getPrincipalId());
        assertEquals(RecipeGrant.PERM_USE, rows.get(1).getPermission());
    }

    @Test
    void optionsOnlyOffersRecipeRelatedRoles() {
        when(accessGuard.isConsoleClient(any())).thenReturn(true);
        when(roleMapper.listRoles()).thenReturn(List.of(
                role("RECIPE_MANAGER", "配方管理员"),
                role("RELEASE_TRACK", "发版轨迹"),
                role("MENU_VERSION_STATS", "版本分布统计（菜单角色）"),
                role("WALL_TEAM", "墙团队")));
        when(roleMapper.listRoleCodesWithPermissions(anyList()))
                .thenReturn(List.of("RECIPE_MANAGER"));
        // 已授过配方的角色也要保留，否则历史配置在编辑器里看不到、取消不了
        when(recipeGrantMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(grant(1L, RecipeGrant.TYPE_ROLE, "WALL_TEAM", RecipeGrant.PERM_USE)));

        RecipeOptionsVO options = recipeService.options(new OidcPrincipal(
                "u-ops", "ops", "Ops", "", "console", "", 0L, List.of("OPS"), List.of()));

        List<String> roleCodes = options.getRoles().stream()
                .map(RecipeOptionsVO.RoleOption::getRoleCode).toList();
        assertEquals(List.of("RECIPE_MANAGER", "WALL_TEAM"), roleCodes);
        assertFalse(roleCodes.contains("RELEASE_TRACK"));
        assertFalse(roleCodes.contains("MENU_VERSION_STATS"));
    }

    private com.dsh.manager.domain.vo.RoleVO role(String code, String name) {
        com.dsh.manager.domain.vo.RoleVO role = new com.dsh.manager.domain.vo.RoleVO();
        role.setRoleCode(code);
        role.setRoleName(name);
        return role;
    }

    private OidcPrincipal normalUser() {
        return new OidcPrincipal("u-wall", "wall", "Wall", "", "desk", "", 0L,
                List.of("USER"), List.of());
    }

    private RecipeRequest editRequest(Long id) {
        RecipeRequest req = new RecipeRequest();
        req.setId(id);
        req.setRecipeCode("locked");
        req.setTitleZh("锁定");
        req.setTitleEn("Locked");
        req.setSuggestedProfile("wall-locked");
        req.setPlugins(List.of("@scope/a@1.0.0"));
        return req;
    }

    private RecipeGrant grant(Long recipeId, String type, String principalId, String permission) {
        RecipeGrant g = new RecipeGrant();
        g.setRecipeId(recipeId);
        g.setPrincipalType(type);
        g.setPrincipalId(principalId);
        g.setPermission(permission);
        g.setCreateTime(LocalDateTime.now());
        return g;
    }

    private List<ProfileAsset> pluginRowsWithUntyped() {
        return List.of(
                ProfileAsset.of(ProfileAsset.OWNER_RECIPE, 1L, "PLUGIN", "@scope/base@1.0.0",
                        "", "", ProfileAsset.SOURCE_MANUAL, 0),
                ProfileAsset.of(ProfileAsset.OWNER_RECIPE, 1L, "", "@scope/web@1.0.0",
                        "", "", ProfileAsset.SOURCE_MANUAL, 1));
    }

    private Recipe recipe(String code, int status, int sortOrder) {
        Recipe r = new Recipe();
        r.setId(1L);
        r.setRecipeCode(code);
        r.setTitleZh("标题 " + code);
        r.setTitleEn("Title " + code);
        r.setDescZh("描述");
        r.setDescEn("Desc");
        r.setSuggestedProfile("wall-" + code);
        r.setStatus(status);
        r.setSortOrder(sortOrder);
        r.setCreateTime(LocalDateTime.now());
        r.setUpdateTime(LocalDateTime.now());
        return r;
    }
}

