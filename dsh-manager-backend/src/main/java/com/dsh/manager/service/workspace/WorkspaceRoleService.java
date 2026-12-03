package com.dsh.manager.service.workspace;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.WorkspaceRoleSaveRequest;
import com.dsh.manager.domain.entity.WorkspaceGrant;
import com.dsh.manager.domain.entity.WorkspaceRole;
import com.dsh.manager.domain.entity.WorkspaceRoleMember;
import com.dsh.manager.domain.vo.WorkspaceRoleVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.WorkspaceGrantMapper;
import com.dsh.manager.repository.WorkspaceRoleMapper;
import com.dsh.manager.repository.WorkspaceRoleMemberMapper;
import com.dsh.manager.service.auth.OidcPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 工作台本地角色与成员管理。
 *
 * <p>角色只归属一个工作台，编码在工作台内唯一。所有写操作都要求对该工作台有管理权，
 * 与全局 role:manage 无关；删除角色时同事务清理授权行与成员行，避免残留授权。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceRoleService {

    private final WorkspaceRoleMapper roleMapper;
    private final WorkspaceRoleMemberMapper memberMapper;
    private final WorkspaceGrantMapper grantMapper;
    private final WorkspaceService workspaceService;

    public List<WorkspaceRoleVO> list(Long workspaceId, OidcPrincipal principal) {
        workspaceService.requireManageWorkspace(workspaceId, principal);
        return workspaceService.listWorkspaceRoles(workspaceId);
    }

    @Transactional(rollbackFor = Exception.class)
    public WorkspaceRoleVO create(Long workspaceId, WorkspaceRoleSaveRequest req, OidcPrincipal principal) {
        workspaceService.requireManageWorkspace(workspaceId, principal);
        String code = normalizeCode(req.getRoleCode());
        if (roleMapper.selectCount(new QueryWrapper<WorkspaceRole>()
                .eq("workspace_id", workspaceId)
                .eq("scene_code", WorkspaceRole.SCENE_WORKSPACE)
                .eq("role_code", code)) > 0) {
            throw new BizException(ErrorCode.ROLE_ALREADY_EXISTS, "工作台角色编码已存在：" + code);
        }
        LocalDateTime now = LocalDateTime.now();
        WorkspaceRole role = new WorkspaceRole();
        role.setWorkspaceId(workspaceId);
        role.setSceneCode(WorkspaceRole.SCENE_WORKSPACE);
        role.setRoleCode(code);
        role.setRoleName(req.getRoleName().trim());
        role.setDescription(blankToNull(req.getDescription()));
        role.setCreateTime(now);
        role.setUpdateTime(now);
        roleMapper.insert(role);
        replaceMembers(role.getId(), req.getMemberSubs());
        log.info("[WORKSPACE-ROLE] 工作台 {} 新增角色 {}", workspaceId, code);
        return toVO(role);
    }

    @Transactional(rollbackFor = Exception.class)
    public WorkspaceRoleVO update(Long roleId, WorkspaceRoleSaveRequest req, OidcPrincipal principal) {
        WorkspaceRole role = requireRole(roleId);
        workspaceService.requireManageWorkspace(role.getWorkspaceId(), principal);
        String code = normalizeCode(req.getRoleCode());
        // 授权行按角色编码引用，编码创建后不可变；改名只改显示名。
        if (!code.equals(role.getRoleCode())) {
            throw new ParamValidateException("工作台角色编码创建后不可修改");
        }
        role.setRoleName(req.getRoleName().trim());
        role.setDescription(blankToNull(req.getDescription()));
        role.setUpdateTime(LocalDateTime.now());
        roleMapper.updateById(role);
        replaceMembers(role.getId(), req.getMemberSubs());
        log.info("[WORKSPACE-ROLE] 工作台 {} 更新角色 {}", role.getWorkspaceId(), code);
        return toVO(role);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long roleId, OidcPrincipal principal) {
        WorkspaceRole role = requireRole(roleId);
        workspaceService.requireManageWorkspace(role.getWorkspaceId(), principal);
        grantMapper.delete(new QueryWrapper<WorkspaceGrant>()
                .eq("workspace_id", role.getWorkspaceId())
                .eq("principal_type", WorkspaceGrant.TYPE_WORKSPACE_ROLE)
                .eq("principal_id", role.getRoleCode()));
        memberMapper.delete(new QueryWrapper<WorkspaceRoleMember>().eq("role_id", roleId));
        roleMapper.deleteById(roleId);
        log.info("[WORKSPACE-ROLE] 工作台 {} 删除角色 {}", role.getWorkspaceId(), role.getRoleCode());
    }

    private WorkspaceRole requireRole(Long roleId) {
        WorkspaceRole role = roleId == null ? null : roleMapper.selectById(roleId);
        if (role == null) {
            throw new BizException(ErrorCode.ROLE_NOT_FOUND, "工作台角色不存在：" + roleId);
        }
        return role;
    }

    private void replaceMembers(Long roleId, List<String> memberSubs) {
        memberMapper.delete(new QueryWrapper<WorkspaceRoleMember>().eq("role_id", roleId));
        if (memberSubs == null || memberSubs.isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        memberSubs.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .forEach(sub -> {
                    WorkspaceRoleMember member = new WorkspaceRoleMember();
                    member.setRoleId(roleId);
                    member.setUserSub(sub);
                    member.setCreateTime(now);
                    memberMapper.insert(member);
                });
    }

    private WorkspaceRoleVO toVO(WorkspaceRole role) {
        WorkspaceRoleVO vo = new WorkspaceRoleVO();
        vo.setId(role.getId());
        vo.setWorkspaceId(role.getWorkspaceId());
        vo.setSceneCode(role.getSceneCode());
        vo.setRoleCode(role.getRoleCode());
        vo.setRoleName(role.getRoleName());
        vo.setDescription(role.getDescription());
        vo.setCreateTime(role.getCreateTime());
        vo.setUpdateTime(role.getUpdateTime());
        vo.setMemberSubs(memberMapper.selectList(new QueryWrapper<WorkspaceRoleMember>()
                        .eq("role_id", role.getId())).stream()
                .map(WorkspaceRoleMember::getUserSub)
                .filter(StringUtils::hasText)
                .distinct()
                .collect(Collectors.toList()));
        return vo;
    }

    private static String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new ParamValidateException("角色编码不能为空");
        }
        return code.trim().toUpperCase();
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
