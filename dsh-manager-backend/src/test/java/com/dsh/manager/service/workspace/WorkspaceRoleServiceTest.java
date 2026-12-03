package com.dsh.manager.service.workspace;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.WorkspaceRoleSaveRequest;
import com.dsh.manager.domain.entity.WorkspaceGrant;
import com.dsh.manager.domain.entity.WorkspaceRole;
import com.dsh.manager.domain.entity.WorkspaceRoleMember;
import com.dsh.manager.domain.vo.WorkspaceRoleVO;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.WorkspaceGrantMapper;
import com.dsh.manager.repository.WorkspaceRoleMapper;
import com.dsh.manager.repository.WorkspaceRoleMemberMapper;
import com.dsh.manager.service.auth.OidcPrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 工作台本地角色：成员覆盖式保存、编码不可变、删除时清理授权。 */
@ExtendWith(MockitoExtension.class)
class WorkspaceRoleServiceTest {

    @Mock
    private WorkspaceRoleMapper roleMapper;
    @Mock
    private WorkspaceRoleMemberMapper memberMapper;
    @Mock
    private WorkspaceGrantMapper grantMapper;
    @Mock
    private WorkspaceService workspaceService;

    @InjectMocks
    private WorkspaceRoleService service;

    private final OidcPrincipal admin = new OidcPrincipal("admin", "admin", "admin", "", "console", "", 0L,
            List.of(), List.of("workspace:manage"));

    @Test
    void createStoresRoleAndMembers() {
        WorkspaceRoleSaveRequest req = request("reviewer", "审核员", List.of("u1", "u2"));
        when(roleMapper.selectCount(any(QueryWrapper.class))).thenReturn(0L);
        when(roleMapper.insert(any(WorkspaceRole.class))).thenReturn(1);
        when(memberMapper.selectList(any(QueryWrapper.class)))
                .thenReturn(List.of(member(1L, "u1"), member(1L, "u2")));

        WorkspaceRoleVO vo = service.create(7L, req, admin);

        assertEquals("REVIEWER", vo.getRoleCode());
        assertEquals(List.of("u1", "u2"), vo.getMemberSubs());
        ArgumentCaptor<WorkspaceRole> captor = ArgumentCaptor.forClass(WorkspaceRole.class);
        verify(roleMapper).insert(captor.capture());
        assertEquals(7L, captor.getValue().getWorkspaceId());
        assertEquals(WorkspaceRole.SCENE_WORKSPACE, captor.getValue().getSceneCode());
    }

    @Test
    void updateRejectsRoleCodeChange() {
        WorkspaceRole role = role(1L, 7L, "REVIEWER");
        when(roleMapper.selectById(1L)).thenReturn(role);
        WorkspaceRoleSaveRequest req = request("CHANGED", "审核员", List.of());

        assertThrows(ParamValidateException.class, () -> service.update(1L, req, admin));
        verify(roleMapper, never()).updateById(any(WorkspaceRole.class));
    }

    @Test
    void deleteRemovesGrantsAndMembers() {
        when(roleMapper.selectById(1L)).thenReturn(role(1L, 7L, "REVIEWER"));

        service.delete(1L, admin);

        verify(grantMapper).delete(any(QueryWrapper.class));
        verify(memberMapper).delete(any(QueryWrapper.class));
        verify(roleMapper).deleteById(1L);
    }

    private WorkspaceRoleSaveRequest request(String code, String name, List<String> members) {
        WorkspaceRoleSaveRequest req = new WorkspaceRoleSaveRequest();
        req.setRoleCode(code);
        req.setRoleName(name);
        req.setMemberSubs(members);
        return req;
    }

    private WorkspaceRole role(Long id, Long workspaceId, String code) {
        WorkspaceRole role = new WorkspaceRole();
        role.setId(id);
        role.setWorkspaceId(workspaceId);
        role.setSceneCode(WorkspaceRole.SCENE_WORKSPACE);
        role.setRoleCode(code);
        role.setRoleName(code);
        return role;
    }

    private WorkspaceRoleMember member(Long roleId, String sub) {
        WorkspaceRoleMember member = new WorkspaceRoleMember();
        member.setRoleId(roleId);
        member.setUserSub(sub);
        return member;
    }
}
