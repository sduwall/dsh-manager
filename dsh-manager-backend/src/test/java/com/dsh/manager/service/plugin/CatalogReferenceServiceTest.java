package com.dsh.manager.service.plugin;

import com.dsh.manager.domain.entity.ProfileAsset;
import com.dsh.manager.domain.entity.Recipe;
import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.domain.vo.CatalogDeleteResultVO;
import com.dsh.manager.domain.vo.CatalogRefsVO;
import com.dsh.manager.domain.vo.CatalogVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.RecipeMapper;
import com.dsh.manager.repository.WorkspaceMapper;
import com.dsh.manager.service.asset.ProfileAssetService;
import com.dsh.manager.service.push.ForceOfflineNotifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 插件/技能引用检查与受控删除。
 *
 * <p>引用来源是 {@code tbl_profile_asset}（一能力一行，带 cap_code / entry_id），
 * 被引用时普通删除必须拒绝，强制删除必须删掉引用行 + 下线通知。
 */
class CatalogReferenceServiceTest {

    private WorkspaceMapper workspaceMapper;
    private RecipeMapper recipeMapper;
    private PluginService pluginService;
    private ProfileAssetService profileAssetService;
    private ForceOfflineNotifier notifier;
    private CatalogReferenceService service;

    @BeforeEach
    void setUp() {
        workspaceMapper = mock(WorkspaceMapper.class);
        recipeMapper = mock(RecipeMapper.class);
        pluginService = mock(PluginService.class);
        profileAssetService = mock(ProfileAssetService.class);
        notifier = mock(ForceOfflineNotifier.class);
        service = new CatalogReferenceService(workspaceMapper, recipeMapper, pluginService,
                profileAssetService, notifier);
    }

    private CatalogVO pluginCatalog() {
        CatalogVO catalog = new CatalogVO();
        catalog.setId(7L);
        catalog.setCapCode("dsh-wall-notifier");
        catalog.setEntryId("web-app");
        catalog.setName("通知插件");
        catalog.setCapType("PLUGIN");
        return catalog;
    }

    private Workspace workspace(long id, String code, String profile) {
        Workspace w = new Workspace();
        w.setId(id);
        w.setWorkspaceCode(code);
        w.setProfileCode(profile);
        w.setTitleZh(code + "-标题");
        w.setStatus(1);
        return w;
    }

    private ProfileAsset workspaceAsset(long ownerId, String capType, String spec) {
        return ProfileAsset.of(ProfileAsset.OWNER_WORKSPACE, ownerId, capType, spec,
                "dsh-wall-notifier", "web-app", ProfileAsset.SOURCE_PICKED, 0);
    }

    private ProfileAsset recipeAsset(long ownerId, String spec) {
        return ProfileAsset.of(ProfileAsset.OWNER_RECIPE, ownerId, "PLUGIN", spec,
                "dsh-wall-notifier", "web-app", ProfileAsset.SOURCE_PICKED, 0);
    }

    private Recipe recipe(long id, String code, String profile) {
        Recipe r = new Recipe();
        r.setId(id);
        r.setRecipeCode(code);
        r.setTitleZh(code + "-标题");
        r.setSuggestedProfile(profile);
        r.setStatus(1);
        return r;
    }

    @Test
    void referencesListsWorkspacesWhoseAssetsContainEntryId() {
        when(pluginService.findCatalog("PLUGIN", 7L)).thenReturn(pluginCatalog());
        // 精确匹配由库里的 (cap_type, entry_id) 索引完成，大小写不同的值根本不会走到这里
        when(profileAssetService.findByCap(eq("PLUGIN"), anyCollection(), anyCollection()))
                .thenReturn(List.of(workspaceAsset(1L, "PLUGIN", "web-app")));
        when(profileAssetService.ownersHavingCap(ProfileAsset.OWNER_WORKSPACE, "PLUGIN"))
                .thenReturn(Set.of(1L, 3L));
        when(workspaceMapper.selectList(any())).thenReturn(List.of(
                workspace(1L, "ws-a", "profile-a"),
                workspace(2L, "ws-b", "profile-a"),
                workspace(3L, "ws-c", "profile-b")));

        CatalogRefsVO refs = service.references("PLUGIN", 7L);

        assertEquals(7L, refs.getId());
        assertEquals("web-app", refs.getEntryId());
        assertEquals(1, refs.getTotal());
        assertEquals(List.of("ws-a"),
                refs.getWorkspaces().stream().map(CatalogRefsVO.WorkspaceRef::getWorkspaceCode).toList());
        assertEquals(List.of("profile-a"), refs.getProfileCodes());
        assertEquals("PLUGIN", refs.getWorkspaces().get(0).getRefField());
        // 一条同类型引用行都没有的工作台 = 不裁剪：不算显式引用，但要单独提示
        assertEquals(1, refs.getImplicitTotal());
        assertEquals(List.of("ws-b"), refs.getImplicitWorkspaceCodes());
    }

    @Test
    void skillsUseSkillCapType() {
        CatalogVO skill = new CatalogVO();
        skill.setId(9L);
        skill.setCapCode("voice-review");
        skill.setEntryId("voice-review");
        skill.setCapType("SKILL");
        when(pluginService.findCatalog("SKILL", 9L)).thenReturn(skill);
        when(profileAssetService.findByCap(eq("SKILL"), anyCollection(), anyCollection()))
                .thenReturn(List.of(workspaceAsset(4L, "SKILL", "voice-review")));
        when(profileAssetService.ownersHavingCap(ProfileAsset.OWNER_WORKSPACE, "SKILL"))
                .thenReturn(Set.of(4L));
        when(workspaceMapper.selectList(any())).thenReturn(List.of(workspace(4L, "ws-skill", "profile-s")));

        CatalogRefsVO refs = service.references("SKILL", 9L);

        assertEquals(1, refs.getTotal());
        assertEquals("SKILL", refs.getWorkspaces().get(0).getRefField());
        // 技能引用行只查 SKILL，不会把同名插件算进来
        verify(profileAssetService, never()).findByCap(eq("PLUGIN"), anyCollection(), anyCollection());
    }

    @Test
    void deleteIsRejectedWhileReferenced() {
        when(pluginService.findCatalog("PLUGIN", 7L)).thenReturn(pluginCatalog());
        when(profileAssetService.findByCap(eq("PLUGIN"), anyCollection(), anyCollection()))
                .thenReturn(List.of(workspaceAsset(1L, "PLUGIN", "web-app")));
        when(profileAssetService.ownersHavingCap(ProfileAsset.OWNER_WORKSPACE, "PLUGIN"))
                .thenReturn(Set.of(1L));
        when(workspaceMapper.selectList(any())).thenReturn(List.of(workspace(1L, "ws-a", "profile-a")));

        BizException ex = assertThrows(BizException.class, () -> service.delete("PLUGIN", 7L, false, null));

        assertEquals(ErrorCode.CATALOG_IN_USE, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("ws-a"), "拒绝删除时必须列出引用方: " + ex.getMessage());
        verify(pluginService, never()).deleteCatalog(anyString(), anyLong());
        verify(profileAssetService, never()).deleteByCap(anyString(), anyCollection(), anyCollection());
        verify(notifier, never()).forceOffline(any(), any(), any(), any());
    }

    @Test
    void forceDeleteRemovesReferencesAndNotifiesClients() {
        when(pluginService.findCatalog("PLUGIN", 7L)).thenReturn(pluginCatalog());
        when(profileAssetService.findByCap(eq("PLUGIN"), anyCollection(), anyCollection()))
                .thenReturn(List.of(workspaceAsset(1L, "PLUGIN", "web-app")));
        when(profileAssetService.ownersHavingCap(ProfileAsset.OWNER_WORKSPACE, "PLUGIN"))
                .thenReturn(Set.of(1L));
        when(profileAssetService.deleteByCap(anyString(), anyCollection(), anyCollection())).thenReturn(1);
        when(workspaceMapper.selectList(any())).thenReturn(List.of(
                workspace(1L, "ws-a", "profile-a"),
                workspace(2L, "ws-b", "profile-b")));
        when(notifier.forceOffline(anyList(), anyList(), anyString(), anyString())).thenReturn(2);

        CatalogDeleteResultVO result = service.delete("PLUGIN", 7L, true, "管理员强制删除");

        assertEquals(1, result.getRemovedWorkspaceCount());
        assertEquals(List.of("ws-a"), result.getWorkspaceCodes());
        assertEquals(List.of("profile-a"), result.getProfileCodes());
        assertEquals(2, result.getNotifiedClientCount());

        // 引用行整批删除，不再逐条回写 JSON 列
        verify(profileAssetService).deleteByCap(eq("PLUGIN"), argThat(c -> c.contains("dsh-wall-notifier")),
                argThat(e -> e.contains("web-app")));
        verify(pluginService).deleteCatalog("PLUGIN", 7L);
        verify(notifier).forceOffline(List.of("profile-a"), List.of("ws-a"),
                "dsh-wall-notifier", "管理员强制删除");
        verify(workspaceMapper, never()).updateById(any(Workspace.class));
    }

    @Test
    void forceDeleteWithoutReferencesSkipsNotification() {
        when(pluginService.findCatalog("PLUGIN", 7L)).thenReturn(pluginCatalog());
        when(profileAssetService.findByCap(eq("PLUGIN"), anyCollection(), anyCollection()))
                .thenReturn(List.of());
        when(profileAssetService.ownersHavingCap(ProfileAsset.OWNER_WORKSPACE, "PLUGIN"))
                .thenReturn(Set.of(2L));
        when(workspaceMapper.selectList(any())).thenReturn(List.of(workspace(2L, "ws-b", "profile-b")));

        CatalogDeleteResultVO result = service.delete("PLUGIN", 7L, true, null);

        assertEquals(0, result.getRemovedWorkspaceCount());
        assertEquals(0, result.getNotifiedClientCount());
        verify(pluginService).deleteCatalog("PLUGIN", 7L);
        verify(notifier, never()).forceOffline(any(), any(), any(), any());
    }

    @Test
    void missingCatalogFailsWithNotFound() {
        when(pluginService.findCatalog("PLUGIN", 7L)).thenReturn(null);

        BizException ex = assertThrows(BizException.class, () -> service.references("PLUGIN", 7L));
        assertEquals(ErrorCode.CATALOG_NOT_FOUND, ex.getErrorCode());
    }

    // ===== 配方（profile 配方）引用 =====

    @Test
    void recipesAreMatchedByAssetRows() {
        CatalogVO catalog = pluginCatalog();
        catalog.setInstallSpec("@scope/pkg@^1.0.0");
        when(pluginService.findCatalog("PLUGIN", 7L)).thenReturn(catalog);
        when(profileAssetService.findByCap(eq("PLUGIN"), anyCollection(), anyCollection()))
                .thenReturn(List.of(recipeAsset(11L, "@scope/pkg@1.0.0")));
        when(profileAssetService.ownersHavingCap(ProfileAsset.OWNER_WORKSPACE, "PLUGIN"))
                .thenReturn(Set.of());
        when(profileAssetService.listManual(ProfileAsset.OWNER_RECIPE)).thenReturn(List.of());
        when(workspaceMapper.selectList(any())).thenReturn(List.of());
        when(recipeMapper.selectList(any())).thenReturn(List.of(
                recipe(11L, "web-workbench", "wall-web"),
                recipe(12L, "agent-team", "wall-agent-team")));

        CatalogRefsVO refs = service.references("PLUGIN", 7L);

        assertEquals(0, refs.getTotal(), "工作台没有显式引用");
        assertEquals(1, refs.getRecipeTotal());
        assertEquals("web-workbench", refs.getRecipes().get(0).getRecipeCode());
        // 配方里写的是带版本号的规格，回显原样，便于管理员对照
        assertEquals("@scope/pkg@1.0.0", refs.getRecipes().get(0).getBundleSpec());
        // 配方的 suggested_profile 也要参与强制下线
        assertEquals(List.of("wall-web"), refs.getProfileCodes());
    }

    @Test
    void manualRecipeSpecStillCountsAsReference() {
        CatalogVO catalog = pluginCatalog();
        catalog.setInstallSpec("@scope/pkg@1.0.0");
        when(pluginService.findCatalog("PLUGIN", 7L)).thenReturn(catalog);
        when(profileAssetService.findByCap(eq("PLUGIN"), anyCollection(), anyCollection()))
                .thenReturn(List.of());
        when(profileAssetService.ownersHavingCap(ProfileAsset.OWNER_WORKSPACE, "PLUGIN"))
                .thenReturn(Set.of());
        // 当时目录里还没有这条记录，配方里的包规格被存成了 MANUAL（cap_type 空）
        when(profileAssetService.listManual(ProfileAsset.OWNER_RECIPE)).thenReturn(List.of(
                ProfileAsset.of(ProfileAsset.OWNER_RECIPE, 11L, "", "@scope/pkg@^2.0.0",
                        "", "", ProfileAsset.SOURCE_MANUAL, 0)));
        when(workspaceMapper.selectList(any())).thenReturn(List.of());
        when(recipeMapper.selectList(any())).thenReturn(List.of(recipe(11L, "web-workbench", "wall-web")));

        CatalogRefsVO refs = service.references("PLUGIN", 7L);

        assertEquals(1, refs.getRecipeTotal());
        assertEquals("@scope/pkg@^2.0.0", refs.getRecipes().get(0).getBundleSpec());
    }

    @Test
    void deleteIsRejectedWhenOnlyRecipeReferences() {
        CatalogVO catalog = pluginCatalog();
        catalog.setInstallSpec("@scope/pkg@1.0.0");
        when(pluginService.findCatalog("PLUGIN", 7L)).thenReturn(catalog);
        when(profileAssetService.findByCap(eq("PLUGIN"), anyCollection(), anyCollection()))
                .thenReturn(List.of(recipeAsset(11L, "@scope/pkg@1.0.0")));
        when(profileAssetService.ownersHavingCap(ProfileAsset.OWNER_WORKSPACE, "PLUGIN"))
                .thenReturn(Set.of());
        when(profileAssetService.listManual(ProfileAsset.OWNER_RECIPE)).thenReturn(List.of());
        when(workspaceMapper.selectList(any())).thenReturn(List.of());
        when(recipeMapper.selectList(any())).thenReturn(List.of(recipe(11L, "web-workbench", "wall-web")));

        BizException ex = assertThrows(BizException.class, () -> service.delete("PLUGIN", 7L, false, null));

        assertEquals(ErrorCode.CATALOG_IN_USE, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("web-workbench"), ex.getMessage());
        verify(pluginService, never()).deleteCatalog(anyString(), anyLong());
    }

    @Test
    void forceDeleteRemovesRecipeAssetsAndOfflinesRecipeProfile() {
        CatalogVO catalog = pluginCatalog();
        catalog.setInstallSpec("@scope/pkg@1.0.0");
        when(pluginService.findCatalog("PLUGIN", 7L)).thenReturn(catalog);
        when(profileAssetService.findByCap(eq("PLUGIN"), anyCollection(), anyCollection()))
                .thenReturn(List.of(recipeAsset(11L, "@scope/pkg@1.0.0")));
        when(profileAssetService.ownersHavingCap(ProfileAsset.OWNER_WORKSPACE, "PLUGIN"))
                .thenReturn(Set.of());
        when(profileAssetService.listManual(ProfileAsset.OWNER_RECIPE)).thenReturn(List.of());
        when(profileAssetService.deleteByCap(anyString(), anyCollection(), anyCollection())).thenReturn(1);
        when(workspaceMapper.selectList(any())).thenReturn(List.of());
        when(recipeMapper.selectList(any())).thenReturn(List.of(recipe(11L, "web-workbench", "wall-web")));
        when(notifier.forceOffline(anyList(), anyList(), anyString(), anyString())).thenReturn(1);

        CatalogDeleteResultVO result = service.delete("PLUGIN", 7L, true, "强制删除");

        assertEquals(0, result.getRemovedWorkspaceCount());
        assertEquals(1, result.getRemovedRecipeCount());
        assertEquals(List.of("web-workbench"), result.getRecipeCodes());
        assertEquals(List.of("wall-web"), result.getProfileCodes());
        assertEquals(1, result.getNotifiedClientCount());
        verify(recipeMapper, never()).updateById(any(Recipe.class));
        verify(notifier).forceOffline(List.of("wall-web"), List.of(), "dsh-wall-notifier", "强制删除");
    }
}
