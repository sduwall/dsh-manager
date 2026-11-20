package com.dsh.manager.service.workspace;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.WorkspaceRequest;
import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.domain.vo.WorkspaceVO;
import com.dsh.manager.repository.WorkspaceMapper;
import com.dsh.manager.service.auth.AccessGuard;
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
 * 工作台目录服务单测：客户端只读上架、管理列表权限、插件白名单/技能集序列化、
 * 唯一码校验、以及「空白名单 = 不裁剪插件」这一隔离语义的关键口径。
 */
@ExtendWith(MockitoExtension.class)
class WorkspaceServiceTest {

    @Mock
    private WorkspaceMapper workspaceMapper;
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
        // 客户端只读路径不需要管理权限
        verify(accessGuard, never()).requireConsole(anyString());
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
        when(workspaceMapper.selectById(any())).thenAnswer(inv -> inv.getArgument(0));

        workspaceService.save(req);

        ArgumentCaptor<Workspace> captor = ArgumentCaptor.forClass(Workspace.class);
        verify(workspaceMapper).insert(captor.capture());
        Workspace inserted = captor.getValue();
        // 空白剔除 + 去重，插件白名单顺序保留
        assertEquals("[\"web-app\",\"tool-bash\"]", inserted.getPluginIdsJson());
        assertEquals("[\"review\"]", inserted.getSkillsJson());
        assertEquals("wall-profile", inserted.getProfileCode());
        verify(accessGuard).requireConsole("workspace:manage");
    }

    @Test
    void emptyPluginIdsMeansNoTrim() {
        // 空白名单 = 不裁剪插件（全量启用父 profile 插件），落库应为 "[]" 而非 null
        WorkspaceRequest req = new WorkspaceRequest();
        req.setWorkspaceCode("wall-plain");
        req.setProfileCode("wall-profile");
        req.setTitleZh("朴素工作台");
        req.setTitleEn("Plain");
        req.setPluginIds(Collections.emptyList());
        req.setSkills(null);
        when(workspaceMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        when(workspaceMapper.insert(any(Workspace.class))).thenReturn(1);
        when(workspaceMapper.selectById(any())).thenAnswer(inv -> inv.getArgument(0));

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
