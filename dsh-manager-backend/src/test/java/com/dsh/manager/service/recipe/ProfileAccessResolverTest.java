package com.dsh.manager.service.recipe;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.entity.Workspace;
import com.dsh.manager.domain.entity.WorkspaceGrant;
import com.dsh.manager.repository.WorkspaceGrantMapper;
import com.dsh.manager.repository.WorkspaceMapper;
import com.dsh.manager.service.auth.OidcPrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * profile 权限折算：工作台授权 → profile_code / workspace_code 两个键。
 *
 * <p>关键在于历史数据里「建议 Profile」填的是工作台码，所以两个键都要覆盖，
 * 否则继承会静默失效（配方看不见但没有任何报错）。
 */
@ExtendWith(MockitoExtension.class)
class ProfileAccessResolverTest {

    @Mock
    private WorkspaceMapper workspaceMapper;
    @Mock
    private WorkspaceGrantMapper workspaceGrantMapper;

    @InjectMocks
    private ProfileAccessResolver resolver;

    @Test
    void useGrantOnWorkspaceCoversBothProfileAndWorkspaceKey() {
        Workspace wallWeb = workspace(1L, "wall-web", "wall");
        when(workspaceMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(wallWeb));
        when(workspaceGrantMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(grant(1L, WorkspaceGrant.TYPE_USER, "u-wall", WorkspaceGrant.PERM_USE)));

        ProfileAccess access = resolver.resolve(user());

        assertTrue(access.canUse("wall-web"), "工作台码键必须命中");
        assertTrue(access.canUse("wall"), "profile 码键必须命中");
        assertFalse(access.canManage("wall"), "只有使用授权不能管理");
        assertFalse(access.anyManage());
    }

    @Test
    void manageGrantImpliesUse() {
        Workspace wallWeb = workspace(1L, "wall-web", "wall");
        when(workspaceMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(wallWeb));
        when(workspaceGrantMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(grant(1L, WorkspaceGrant.TYPE_ROLE, "OPS", WorkspaceGrant.PERM_MANAGE)));

        ProfileAccess access = resolver.resolve(
                new OidcPrincipal("u-ops", "ops", "Ops", "", "console", "", 0L, List.of("OPS"), List.of()));

        assertTrue(access.canManage("wall"));
        assertTrue(access.canUse("wall"));
        assertTrue(access.anyManage());
    }

    @Test
    void grantOnAnotherWorkspaceDoesNotLeak() {
        Workspace wallWeb = workspace(1L, "wall-web", "wall");
        Workspace agent = workspace(2L, "wall-agent-team", "wall-agent-team");
        when(workspaceMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(wallWeb, agent));
        when(workspaceGrantMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(grant(2L, WorkspaceGrant.TYPE_USER, "u-wall", WorkspaceGrant.PERM_USE)));

        ProfileAccess access = resolver.resolve(user());

        assertTrue(access.canUse("wall-agent-team"));
        assertFalse(access.canUse("wall-web"), "别的工作台授权不能串到同名前缀的 profile");
    }

    @Test
    void globalManageShortCircuitsWithoutQueries() {
        OidcPrincipal admin = new OidcPrincipal("u-admin", "admin", "Admin", "", "console", "", 0L,
                List.of("ADMIN"), List.of());
        ProfileAccess access = resolver.resolve(admin);

        assertTrue(access.canManage("任意 profile"));
        assertTrue(access.canUse("任意 profile"));
        verifyNoInteractions(workspaceMapper, workspaceGrantMapper);
    }

    @Test
    void nullPrincipalHasNothing() {
        assertFalse(resolver.resolve(null).canUse("wall"));
        verifyNoInteractions(workspaceMapper, workspaceGrantMapper);
    }

    private static OidcPrincipal user() {
        return new OidcPrincipal("u-wall", "wall", "Wall", "", "desk", "", 0L,
                List.of("USER"), List.of());
    }

    private static Workspace workspace(Long id, String code, String profile) {
        Workspace w = new Workspace();
        w.setId(id);
        w.setWorkspaceCode(code);
        w.setProfileCode(profile);
        return w;
    }

    private static WorkspaceGrant grant(Long workspaceId, String type, String principalId, String permission) {
        WorkspaceGrant g = new WorkspaceGrant();
        g.setWorkspaceId(workspaceId);
        g.setPrincipalType(type);
        g.setPrincipalId(principalId);
        g.setPermission(permission);
        return g;
    }
}
