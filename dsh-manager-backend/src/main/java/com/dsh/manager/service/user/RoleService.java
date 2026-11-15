package com.dsh.manager.service.user;

import com.dsh.manager.domain.dto.PermissionUpdateRequest;
import com.dsh.manager.domain.dto.RolePermissionsRequest;
import com.dsh.manager.domain.dto.RoleSaveRequest;
import com.dsh.manager.domain.vo.PermissionVO;
import com.dsh.manager.domain.vo.RoleVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.RoleMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * 角色与权限点管理：读操作需 role:list / permission:list，写操作需 role:manage / permission:manage，
 * 且<b>一律只接受管控端 token</b>——桌面客户端没有管理员概念，不能查看或改动角色/权限配置。
 *
 * <p>权限点编码是代码常量（{@link Permission}）的契约，因此只开放「显示名/说明」编辑，
 * 不提供运行时新增或删除；新增权限点由发版时同步 DDL 与常量完成。
 * 内置 ADMIN 角色不允许删除，且强制保留 role:manage，避免管理员把自己锁在系统外。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoleService {

    private final RoleMapper roleMapper;
    private final AccessGuard accessGuard;

    public List<RoleVO> listRoles() {
        accessGuard.requireConsole(Permission.ROLE_LIST);
        List<RoleVO> roles = roleMapper.listRoles();
        for (RoleVO role : roles) {
            role.setPermissions(roleMapper.listPermissionsOfRole(role.getRoleCode()));
            role.setUserCount(roleMapper.countUsers(role.getRoleCode()));
        }
        return roles;
    }

    @Transactional(rollbackFor = Exception.class)
    public RoleVO createRole(RoleSaveRequest req) {
        accessGuard.requireConsole(Permission.ROLE_MANAGE);
        String code = normalizeCode(req.getRoleCode());
        if (roleMapper.countRole(code) > 0) {
            throw new BizException(ErrorCode.ROLE_ALREADY_EXISTS, "角色编码已存在：" + code);
        }
        roleMapper.insertRole(code, req.getRoleName().trim(), blankToNull(req.getDescription()));
        log.info("[RBAC] 新增角色 {}", code);
        return roleVO(code);
    }

    @Transactional(rollbackFor = Exception.class)
    public RoleVO updateRole(String roleCode, RoleSaveRequest req) {
        accessGuard.requireConsole(Permission.ROLE_MANAGE);
        requireRole(roleCode);
        roleMapper.updateRole(roleCode, req.getRoleName().trim(), blankToNull(req.getDescription()));
        log.info("[RBAC] 更新角色 {}", roleCode);
        return roleVO(roleCode);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRole(String roleCode) {
        accessGuard.requireConsole(Permission.ROLE_MANAGE);
        requireRole(roleCode);
        if (isBuiltin(roleCode)) {
            throw new BizException(ErrorCode.ROLE_BUILTIN_PROTECTED, "内置角色不允许删除");
        }
        if (roleMapper.countUsers(roleCode) > 0) {
            throw new BizException(ErrorCode.ROLE_IN_USE, "角色仍有关联用户，请先转移用户");
        }
        roleMapper.deleteRolePermissions(roleCode);
        roleMapper.deleteRole(roleCode);
        log.info("[RBAC] 删除角色 {}", roleCode);
    }

    /** 覆盖式设置角色权限；只有具备 role:manage 才能调用。 */
    @Transactional(rollbackFor = Exception.class)
    public RoleVO setPermissions(String roleCode, RolePermissionsRequest req) {
        accessGuard.requireConsole(Permission.ROLE_MANAGE);
        requireRole(roleCode);
        List<String> codes = (req.getPermissionCodes() == null ? List.<String>of() : req.getPermissionCodes())
                .stream().filter(Objects::nonNull).map(String::trim).filter(s -> !s.isEmpty())
                .distinct().toList();
        for (String code : codes) {
            if (roleMapper.countPermission(code) == 0) {
                throw new BizException(ErrorCode.PERMISSION_NOT_FOUND, "权限点不存在：" + code);
            }
        }
        if (Permission.ROLE_ADMIN.equals(roleCode) && !codes.contains(Permission.ROLE_MANAGE)) {
            throw new ParamValidateException("内置管理员必须保留 role:manage 权限，避免系统无法再管理权限");
        }
        roleMapper.deleteRolePermissions(roleCode);
        for (String code : codes) {
            roleMapper.insertRolePermission(roleCode, code);
        }
        log.info("[RBAC] 角色 {} 权限已更新，共 {} 项", roleCode, codes.size());
        return roleVO(roleCode);
    }

    public List<PermissionVO> listPermissions() {
        accessGuard.requireConsole(Permission.PERMISSION_LIST);
        List<PermissionVO> permissions = roleMapper.listPermissions();
        for (PermissionVO vo : permissions) {
            vo.setRoles(roleMapper.listRolesOfPermission(vo.getPermissionCode()));
        }
        return permissions;
    }

    /** 仅维护显示名与说明；权限编码是代码契约，不允许运行时改动。 */
    @Transactional(rollbackFor = Exception.class)
    public PermissionVO updatePermission(String code, PermissionUpdateRequest req) {
        accessGuard.requireConsole(Permission.PERMISSION_MANAGE);
        if (roleMapper.countPermission(code) == 0) {
            throw new BizException(ErrorCode.PERMISSION_NOT_FOUND, "权限点不存在：" + code);
        }
        roleMapper.updatePermission(code, req.getPermissionName().trim(), blankToNull(req.getDescription()));
        log.info("[RBAC] 更新权限点说明 {}", code);
        PermissionVO vo = permissionVO(code);
        vo.setRoles(roleMapper.listRolesOfPermission(code));
        return vo;
    }

    private RoleVO roleVO(String roleCode) {
        RoleVO vo = roleMapper.listRoles().stream()
                .filter(r -> roleCode.equals(r.getRoleCode())).findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.ROLE_NOT_FOUND, "角色不存在：" + roleCode));
        vo.setPermissions(roleMapper.listPermissionsOfRole(roleCode));
        vo.setUserCount(roleMapper.countUsers(roleCode));
        return vo;
    }

    private PermissionVO permissionVO(String code) {
        return roleMapper.listPermissions().stream()
                .filter(p -> code.equals(p.getPermissionCode())).findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.PERMISSION_NOT_FOUND, "权限点不存在：" + code));
    }

    private void requireRole(String roleCode) {
        if (roleMapper.countRole(roleCode) == 0) {
            throw new BizException(ErrorCode.ROLE_NOT_FOUND, "角色不存在：" + roleCode);
        }
    }

    private boolean isBuiltin(String roleCode) {
        Integer builtin = roleMapper.selectBuiltin(roleCode);
        return builtin != null && builtin == 1;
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
