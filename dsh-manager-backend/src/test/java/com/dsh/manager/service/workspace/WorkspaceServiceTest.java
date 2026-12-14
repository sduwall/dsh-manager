package com.dsh.manager.service.workspace;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.WorkspaceRequest;
import com.dsh.manager.domain.entity.ProfileAsset;
import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.domain.entity.WorkspaceGrant;
import com.dsh.manager.domain.entity.WorkspaceRole;
import com.dsh.manager.domain.entity.WorkspaceRoleMember;
import com.dsh.manager.domain.vo.WorkspaceOptionsVO;
import com.dsh.manager.domain.vo.WorkspaceVO;
import com.dsh.manager.repository.RoleMapper;
import com.dsh.manager.repository.UserMapper;
import com.dsh.manager.repository.WorkspaceGrantMapper;
import com.dsh.manager.repository.WorkspaceMapper;
import com.dsh.manager.repository.WorkspaceRoleMapper;
import com.dsh.manager.repository.WorkspaceRoleMemberMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.asset.CapabilityCatalogLookup;
import com.dsh.manager.service.asset.ProfileAssetService;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 工作台目录服务单测：客户端只读上架、按 grant 过滤、授权行重建、
 * 插件白名单/技能集序列化、唯一码校验，以及「空白名单 = 不裁剪插件」关键口径。
 */
@ExtendWith(MockitoExtension.class)
class WorkspaceServiceTest {

    @Mock
    private WorkspaceMapper workspaceMapper;
    @Mock
    private WorkspaceGrantMapper workspaceGrantMapper;
    @Mock
    private WorkspaceRoleMapper workspaceRoleMapper;
    @Mock
    private WorkspaceRoleMemberMapper workspaceRoleMemberMapper;
    @Mock
    private RoleMapper roleMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private WorkspaceIconService iconService;
    @Mock
    private AccessGuard accessGuard;
    @Mock
    private ProfileAssetService profileAssetService;
    @Mock
    private CapabilityCatalogLookup catalogLookup;

    @InjectMocks
    private WorkspaceService workspaceService;

    @Test
    void listPublishedFiltersStatusAndSorts() {
        Workspace a = workspace("wall-web", "wall-web", 1, 10);
        Workspace b = workspace("wall-acp", "wall-acp", 1, 20);
        when(workspaceMapper.selectList(any(QueryWrapper.class))).thenReturn(Arrays.asList(a, b));

        List<WorkspaceVO> list = workspaceService.listPublished();

        assertEquals(2, list.size());
        assertEquals("wall-web", list.get(0).getWorkspaceCode());
        assertEquals("wall-web", list.get(0).getProfileCode());
        verify(accessGuard, never()).requireConsole(anyString());
    }

    @Test
    void listPublishedFiltersByWorkspaceUseGrant() {
        Workspace granted = workspace("granted", "wall-web", 1, 10);
        granted.setId(1L);
        Workspace hidden = workspace("hidden", "wall-web", 1, 20);
        hidden.setId(2L);
        when(workspaceMapper.selectList(any(QueryWrapper.class))).thenReturn(Arrays.asList(granted, hidden));
        // 只有工作台 1 给 u1 授权
        when(workspaceGrantMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(grant(1L, WorkspaceGrant.TYPE_USER, "u1", WorkspaceGrant.PERM_USE)));

        OidcPrincipal user = new OidcPrincipal("u1", "u1", "u1", "", "desktop", "", 0L,
                List.of("USER"), List.of());
        List<WorkspaceVO> list = workspaceService.listPublished(user);

        assertEquals(1, list.size());
        assertEquals("granted", list.get(0).getWorkspaceCode());
    }

    @Test
    void listPublishedLetsSuperAdminSeeAllPublished() {
        Workspace a = workspace("a", "wall-web", 1, 10);
        a.setId(1L);
        when(workspaceMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(a));

        OidcPrincipal admin = new OidcPrincipal("admin", "admin", "admin", "", "desktop", "", 0L,
                List.of(), List.of("workspace:manage"));
        List<WorkspaceVO> list = workspaceService.listPublished(admin);

        assertEquals(1, list.size());
    }

    @Test
    void saveRebuildsGrantRowsAndKeepsIcon() {
        WorkspaceRequest req = new WorkspaceRequest();
        req.setWorkspaceCode("wall-acl");
        req.setProfileCode("wall-profile");
        req.setTitleZh("授权工作台");
        req.setTitleEn("Acl Workspace");
        req.setIconBase64("iVBORw0KGgo=");
        req.setManageRoles(List.of("WORKSPACE_MANAGER"));
        req.setUseRoles(List.of("USER"));
        req.setManageUsers(List.of("admin-sub"));
        req.setUseUsers(List.of("u1", "u2"));
        when(workspaceMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        when(workspaceMapper.insert(any(Workspace.class))).thenReturn(1);

        workspaceService.save(req);

        ArgumentCaptor<Workspace> captor = ArgumentCaptor.forClass(Workspace.class);
        verify(workspaceMapper).insert(captor.capture());
        assertEquals("iVBORw0KGgo=", captor.getValue().getIconBase64());

        // 先删旧授权行，再按 4 组重建：1 + 1 + 1 + 2 = 5 行
        verify(workspaceGrantMapper).delete(any(QueryWrapper.class));
        ArgumentCaptor<WorkspaceGrant> gc = ArgumentCaptor.forClass(WorkspaceGrant.class);
        verify(workspaceGrantMapper, times(5)).insert(gc.capture());
        List<WorkspaceGrant> rows = gc.getAllValues();
        assertTrue(rows.stream().anyMatch(r -> WorkspaceGrant.TYPE_ROLE.equals(r.getPrincipalType())
                && WorkspaceGrant.PERM_MANAGE.equals(r.getPermission())
                && "WORKSPACE_MANAGER".equals(r.getPrincipalId())));
        assertTrue(rows.stream().anyMatch(r -> WorkspaceGrant.TYPE_USER.equals(r.getPrincipalType())
                && WorkspaceGrant.PERM_USE.equals(r.getPermission())
                && "u2".equals(r.getPrincipalId())));
    }

    @Test
    void saveGeneratesDefaultIconWhenNotUploaded() {
        WorkspaceRequest req = new WorkspaceRequest();
        req.setWorkspaceCode("wall-default-icon");
        req.setProfileCode("wall-profile");
        req.setTitleZh("语音复盘");
        req.setTitleEn("Voice Review");
        when(workspaceMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        when(workspaceMapper.insert(any(Workspace.class))).thenReturn(1);
        when(iconService.defaultIcon("语音复盘")).thenReturn("GENERATED");

        workspaceService.save(req);

        ArgumentCaptor<Workspace> captor = ArgumentCaptor.forClass(Workspace.class);
        verify(workspaceMapper).insert(captor.capture());
        assertEquals("GENERATED", captor.getValue().getIconBase64());
    }

    @Test
    void listFillsDefaultIconForRowsWithoutIcon() {
        Workspace noIcon = workspace("no-icon", "wall-web", 1, 10);
        noIcon.setId(1L);
        Workspace custom = workspace("custom", "wall-web", 1, 20);
        custom.setId(2L);
        custom.setIconBase64("iVBORw0KGgo=");
        when(workspaceMapper.selectList(any(QueryWrapper.class))).thenReturn(Arrays.asList(noIcon, custom));
        when(iconService.defaultIcon("标题 no-icon")).thenReturn("GENERATED");

        List<WorkspaceVO> list = workspaceService.listAll();

        assertEquals("GENERATED", list.get(0).getIconBase64());
        assertEquals("iVBORw0KGgo=", list.get(1).getIconBase64());
    }

    @Test
    void listAllRequiresConsolePermission() {
        when(workspaceMapper.selectList(any(QueryWrapper.class))).thenReturn(Collections.emptyList());

        workspaceService.listAll();

        verify(accessGuard).requireConsole("workspace:manage");
    }

    @Test
    void saveSerializesPluginIdsAndSkills() {
        WorkspaceRequest req = new WorkspaceRequest();
        req.setWorkspaceCode("wall-new");
        req.setProfileCode("wall-profile");
        req.setTitleZh("新工作台");
        req.setTitleEn("New Workspace");
        req.setPluginIds(Arrays.asList(" web-app ", " ", "web-app", "tool-bash"));
        req.setSkills(Arrays.asList(" review "));
        when(workspaceMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        when(workspaceMapper.insert(any(Workspace.class))).thenReturn(1);

        workspaceService.save(req);

        ArgumentCaptor<Workspace> captor = ArgumentCaptor.forClass(Workspace.class);
        verify(workspaceMapper).insert(captor.capture());
        assertEquals("wall-profile", captor.getValue().getProfileCode());
        // 插件/技能改为引用行落库：去空、去重、按类型分开、带上顺序
        ArgumentCaptor<List<ProfileAsset>> assets = ArgumentCaptor.forClass(List.class);
        verify(profileAssetService).replace(eq(ProfileAsset.OWNER_WORKSPACE), any(), assets.capture());
        List<ProfileAsset> rows = assets.getValue();
        assertEquals(3, rows.size());
        assertEquals(List.of("web-app", "tool-bash"), rows.stream()
                .filter(a -> ProfileAsset.CAP_PLUGIN.equals(a.getCapType()))
                .map(ProfileAsset::getSpec).toList());
        assertEquals(List.of("review"), rows.stream()
                .filter(a -> ProfileAsset.CAP_SKILL.equals(a.getCapType()))
                .map(ProfileAsset::getSpec).toList());
        verify(accessGuard).requireConsole("workspace:manage");
    }

    @Test
    void emptyPluginIdsMeansNoTrim() {
        WorkspaceRequest req = new WorkspaceRequest();
        req.setWorkspaceCode("wall-plain");
        req.setProfileCode("wall-profile");
        req.setTitleZh("朴素工作台");
        req.setTitleEn("Plain");
        req.setPluginIds(Collections.emptyList());
        req.setSkills(null);
        when(workspaceMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        when(workspaceMapper.insert(any(Workspace.class))).thenReturn(1);

        workspaceService.save(req);

        ArgumentCaptor<Workspace> captor = ArgumentCaptor.forClass(Workspace.class);
        verify(workspaceMapper).insert(captor.capture());
        // 空白名单 = 不裁剪：没有任何引用行
        ArgumentCaptor<List<ProfileAsset>> assets = ArgumentCaptor.forClass(List.class);
        verify(profileAssetService).replace(eq(ProfileAsset.OWNER_WORKSPACE), any(), assets.capture());
        assertTrue(assets.getValue().isEmpty());
    }

    @Test
    void saveRejectsDuplicateCode() {
        WorkspaceRequest req = new WorkspaceRequest();
        req.setWorkspaceCode("dup");
        req.setProfileCode("wall-profile");
        req.setTitleZh("重复");
        req.setTitleEn("Dup");
        when(workspaceMapper.selectCount(any(QueryWrapper.class))).thenReturn(1L);

        assertThrows(com.dsh.manager.exception.BizException.class, () -> workspaceService.save(req));
        verify(workspaceMapper, never()).insert(any(Workspace.class));
        verify(workspaceGrantMapper, never()).insert(any(WorkspaceGrant.class));
    }

    @Test
    void saveRejectsMissingProfile() {
        WorkspaceRequest req = new WorkspaceRequest();
        req.setWorkspaceCode("no-profile");
        req.setProfileCode("  ");
        req.setTitleZh("缺归属");
        req.setTitleEn("No Profile");

        assertThrows(com.dsh.manager.exception.BizException.class, () -> workspaceService.save(req));
        verify(workspaceMapper, never()).insert(any(Workspace.class));
    }

    @Test
    void parseListsToleratesBrokenJson() {
        // 出参由引用行回填；无引用行时是空数组（= 不裁剪 / 默认技能根）
        Workspace locale = workspace("ok", "wall-web", 1, 0);
        assertTrue(WorkspaceVO.from(locale).getPluginIds().isEmpty());
        assertTrue(WorkspaceVO.from(locale).getSkills().isEmpty());

        WorkspaceVO vo = WorkspaceVO.from(workspace("ok2", "wall-web", 1, 0));
        vo.applyAssets(List.of(
                ProfileAsset.of(ProfileAsset.OWNER_WORKSPACE, 1L, ProfileAsset.CAP_PLUGIN, "web-app",
                        "", "", ProfileAsset.SOURCE_PICKED, 0),
                ProfileAsset.of(ProfileAsset.OWNER_WORKSPACE, 1L, ProfileAsset.CAP_PLUGIN, "tool-bash",
                        "", "", ProfileAsset.SOURCE_PICKED, 1),
                ProfileAsset.of(ProfileAsset.OWNER_WORKSPACE, 1L, ProfileAsset.CAP_SKILL, "review",
                        "", "", ProfileAsset.SOURCE_PICKED, 2)));
        assertEquals(Arrays.asList("web-app", "tool-bash"), vo.getPluginIds());
        assertEquals(Arrays.asList("review"), vo.getSkills());
    }

    @Test
    void workspaceRoleGrantMatchesOnlyItsOwnWorkspace() {
        Workspace a = workspace("a", "wall-web", 1, 10);
        a.setId(1L);
        Workspace b = workspace("b", "wall-web", 1, 20);
        b.setId(2L);
        when(workspaceMapper.selectList(any(QueryWrapper.class))).thenReturn(Arrays.asList(a, b));
        when(workspaceRoleMemberMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(workspaceRoleMember(10L, "u1")));
        when(workspaceRoleMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(workspaceRole(10L, 1L, "REVIEWER")));
        // 两个工作台都有同名角色授权，但 u1 只属于工作台 1
        when(workspaceGrantMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(
                grant(1L, WorkspaceGrant.TYPE_WORKSPACE_ROLE, "REVIEWER", WorkspaceGrant.PERM_USE),
                grant(2L, WorkspaceGrant.TYPE_WORKSPACE_ROLE, "REVIEWER", WorkspaceGrant.PERM_USE)));

        OidcPrincipal user = new OidcPrincipal("u1", "u1", "u1", "", "desktop", "", 0L,
                List.of("USER"), List.of());
        List<WorkspaceVO> list = workspaceService.listPublished(user);

        assertEquals(1, list.size());
        assertEquals("a", list.get(0).getWorkspaceCode());
    }

    @Test
    void optionsReturnsOnlyCurrentWorkspaceRoles() {
        OidcPrincipal admin = new OidcPrincipal("admin", "admin", "admin", "", "console", "", 0L,
                List.of(), List.of(Permission.WORKSPACE_MANAGE));
        when(accessGuard.isConsoleClient(admin)).thenReturn(true);
        when(workspaceMapper.selectById(1L)).thenReturn(workspace("a", "wall-web", 1, 0));
        when(workspaceRoleMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(workspaceRole(10L, 1L, "REVIEWER")));
        when(workspaceRoleMemberMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(workspaceRoleMember(10L, "u1")));
        when(userMapper.selectPage(anyString(), anyString(), anyInt(), anyString(), anyInt(), anyInt()))
                .thenReturn(List.of());

        WorkspaceOptionsVO options = workspaceService.options(admin, 1L);

        assertEquals(1, options.getRoles().size());
        assertEquals("REVIEWER", options.getRoles().get(0).getRoleCode());
        assertEquals(List.of("u1"), options.getRoles().get(0).getMemberSubs());
        verify(roleMapper, never()).listRoles();
    }

    @Test
    void saveRejectsWorkspaceRoleFromAnotherWorkspace() {
        WorkspaceRequest req = new WorkspaceRequest();
        req.setWorkspaceCode("wall-x");
        req.setProfileCode("wall-profile");
        req.setTitleZh("越权角色");
        req.setTitleEn("Foreign Role");
        req.setManageWorkspaceRoles(List.of("FOREIGN"));
        when(workspaceMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L, 0L);
        when(workspaceMapper.insert(any(Workspace.class))).thenReturn(1);
        when(workspaceRoleMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);

        assertThrows(com.dsh.manager.exception.BizException.class, () -> workspaceService.save(req));
        verify(workspaceGrantMapper, never()).insert(any(WorkspaceGrant.class));
    }

    private WorkspaceGrant grant(Long workspaceId, String type, String principalId, String permission) {
        WorkspaceGrant g = new WorkspaceGrant();
        g.setWorkspaceId(workspaceId);
        g.setPrincipalType(type);
        g.setPrincipalId(principalId);
        g.setPermission(permission);
        g.setCreateTime(LocalDateTime.now());
        return g;
    }

    private WorkspaceRole workspaceRole(Long id, Long workspaceId, String code) {
        WorkspaceRole role = new WorkspaceRole();
        role.setId(id);
        role.setWorkspaceId(workspaceId);
        role.setSceneCode(WorkspaceRole.SCENE_WORKSPACE);
        role.setRoleCode(code);
        role.setRoleName(code);
        return role;
    }

    private WorkspaceRoleMember workspaceRoleMember(Long roleId, String sub) {
        WorkspaceRoleMember member = new WorkspaceRoleMember();
        member.setRoleId(roleId);
        member.setUserSub(sub);
        return member;
    }

    private Workspace workspace(String code, String profile, int status, int sortOrder) {
        Workspace w = new Workspace();
        w.setId(1L);
        w.setWorkspaceCode(code);
        w.setProfileCode(profile);
        w.setTitleZh("标题 " + code);
        w.setTitleEn("Title " + code);
        w.setDescZh("描述");
        w.setDescEn("Desc");
        w.setStatus(status);
        w.setSortOrder(sortOrder);
        w.setCreateTime(LocalDateTime.now());
        w.setUpdateTime(LocalDateTime.now());
        return w;
    }
}

