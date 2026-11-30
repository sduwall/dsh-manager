package com.dsh.manager.service.workspace;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.WorkspaceRequest;
import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.domain.entity.WorkspaceGrant;
import com.dsh.manager.domain.vo.WorkspaceVO;
import com.dsh.manager.repository.WorkspaceGrantMapper;
import com.dsh.manager.repository.WorkspaceMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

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
    private AccessGuard accessGuard;
    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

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
        assertEquals("[\"web-app\",\"tool-bash\"]", captor.getValue().getPluginIdsJson());
        assertEquals("[\"review\"]", captor.getValue().getSkillsJson());
        assertEquals("wall-profile", captor.getValue().getProfileCode());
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
        assertEquals("[]", captor.getValue().getPluginIdsJson());
        assertEquals("[]", captor.getValue().getSkillsJson());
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
        WorkspaceVO vo = WorkspaceVO.from(workspace("ok", "wall-web", 1, 0));
        assertEquals(Arrays.asList("web-app", "tool-bash"), vo.getPluginIds());
        assertEquals(Arrays.asList("review"), vo.getSkills());

        Workspace bad = workspace("bad", "wall-web", 1, 0);
        bad.setPluginIdsJson("not-json");
        bad.setSkillsJson("{oops");
        assertTrue(WorkspaceVO.from(bad).getPluginIds().isEmpty());
        assertTrue(WorkspaceVO.from(bad).getSkills().isEmpty());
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

    private Workspace workspace(String code, String profile, int status, int sortOrder) {
        Workspace w = new Workspace();
        w.setId(1L);
        w.setWorkspaceCode(code);
        w.setProfileCode(profile);
        w.setTitleZh("标题 " + code);
        w.setTitleEn("Title " + code);
        w.setDescZh("描述");
        w.setDescEn("Desc");
        w.setPluginIdsJson("[\"web-app\",\"tool-bash\"]");
        w.setSkillsJson("[\"review\"]");
        w.setStatus(status);
        w.setSortOrder(sortOrder);
        w.setCreateTime(LocalDateTime.now());
        w.setUpdateTime(LocalDateTime.now());
        return w;
    }
}
