package com.dsh.manager.service.user;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.dto.PermissionQueryCondition;
import com.dsh.manager.domain.dto.PermissionUpdateRequest;
import com.dsh.manager.domain.dto.RolePermissionsRequest;
import com.dsh.manager.domain.dto.RoleQueryCondition;
import com.dsh.manager.domain.dto.RoleRecipeGrantRequest;
import com.dsh.manager.domain.dto.RoleSaveRequest;
import com.dsh.manager.domain.entity.Recipe;
import com.dsh.manager.domain.entity.RecipeGrant;
import com.dsh.manager.domain.vo.PermissionVO;
import com.dsh.manager.domain.vo.RoleRecipeGrantVO;
import com.dsh.manager.domain.vo.RoleVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.MenuMapper;
import com.dsh.manager.repository.RecipeGrantMapper;
import com.dsh.manager.repository.RecipeMapper;
import com.dsh.manager.repository.RoleMapper;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final MenuMapper menuMapper;
    private final MenuService menuService;
    private final AccessGuard accessGuard;
    private final RecipeMapper recipeMapper;
    private final RecipeGrantMapper recipeGrantMapper;

    public List<RoleVO> listRoles() {
        accessGuard.requireConsole(Permission.ROLE_LIST);
        List<RoleVO> roles = roleMapper.listRoles();
        roles.forEach(this::enrichRole);
        return roles;
    }

    /**
     * 角色分页列表（管控端「角色管理」表格使用）。
     *
     * <p>每行的权限点、用户数、关联菜单数在分页后逐行补齐：一页最多 100 行，
     * 相对「先全量再前端分页」已经少了大量无谓查询。
     */
    public PageResult<RoleVO> pageRoles(RoleQueryCondition cond) {
        accessGuard.requireConsole(Permission.ROLE_LIST);
        cond.validate();
        int offset = (cond.page() - 1) * cond.size();
        String keyword = cond.normalizedKeyword();
        int builtinFilter = cond.builtinFilter();
        List<RoleVO> rows = roleMapper.selectRolesPage(keyword, builtinFilter, offset, cond.size());
        long total = roleMapper.countRolesPage(keyword, builtinFilter);
        rows.forEach(this::enrichRole);
        return new PageResult<>(rows, total, cond.page(), cond.size());
    }

    private void enrichRole(RoleVO role) {
        role.setPermissions(roleMapper.listPermissionsOfRole(role.getRoleCode()));
        role.setUserCount(roleMapper.countUsers(role.getRoleCode()));
        role.setMenus(menuMapper.listMenuCodesByRole(role.getRoleCode()));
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
        // 菜单关联一并清理：角色不存在后残留的关联会让该菜单对所有人可见。
        menuMapper.deleteRoleMenus(roleCode);
        // 配方授权行同样按角色清理：残留的行会让配方页的授权下拉里出现一个已不存在的角色。
        recipeGrantMapper.delete(new QueryWrapper<RecipeGrant>()
                .eq("principal_type", RecipeGrant.TYPE_ROLE)
                .eq("principal_id", roleCode));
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

    /**
     * 覆盖式设置角色关联的菜单。
     *
     * <p>菜单可见性按树状继承：有父菜单即拥有全部后代菜单；只关联子菜单则看不到同级其他菜单。
     * 这里保存的是直接关联项，继承在计算有效权限时展开。
     */
    @Transactional(rollbackFor = Exception.class)
    public RoleVO setMenus(String roleCode, List<String> menuCodes) {
        accessGuard.requireConsole(Permission.ROLE_MANAGE);
        requireRole(roleCode);
        List<String> codes = menuService.setRoleMenus(roleCode, menuCodes);
        log.info("[RBAC] 角色 {} 菜单关联已更新，共 {} 项", roleCode, codes.size());
        return roleVO(roleCode);
    }

    /**
     * 角色视角的配方授权：全部配方 + 该角色在其上的现有权限（null=未授权）。
     *
     * <p>返回全部配方而非只给已授权的，是因为这个编辑器要能「新增」授权：
     * 只给已授权的列表，前端还得再拉一次全量配方才能画勾选项，两次请求之间也容易错位。
     *
     * <p>只读该角色的 ROLE 行，用户级授权与其它角色不参与回显——角色维护与配方维护
     * 是同一张 {@code tbl_recipe_grant} 的两侧视角，各展示各的那一半。
     */
    public List<RoleRecipeGrantVO> listRecipeGrants(String roleCode) {
        accessGuard.requireConsole(Permission.ROLE_LIST);
        requireRole(roleCode);
        List<Recipe> recipes = recipeMapper.selectList(new QueryWrapper<Recipe>()
                .orderByAsc("sort_order").orderByAsc("id"));
        Map<Long, String> assigned = roleGrantsOf(roleCode);
        List<RoleRecipeGrantVO> rows = new ArrayList<>();
        if (recipes == null) {
            return rows;
        }
        for (Recipe recipe : recipes) {
            if (recipe == null || recipe.getId() == null) {
                continue;
            }
            RoleRecipeGrantVO vo = new RoleRecipeGrantVO();
            vo.setRecipeId(recipe.getId());
            vo.setRecipeCode(recipe.getRecipeCode());
            vo.setTitleZh(recipe.getTitleZh());
            vo.setSuggestedProfile(recipe.getSuggestedProfile());
            vo.setPermission(assigned.get(recipe.getId()));
            rows.add(vo);
        }
        return rows;
    }

    /**
     * 覆盖式设置角色 ↔ 配方授权（管理隐含使用）。
     *
     * <p>只重建该角色的授权行：用户级授权、其它角色的授权都不动，否则在角色页保存一次
     * 就会把配方页里逐条授权给具体用户的结果整体抹掉。同一配方两边都提交时按管理算。
     */
    @Transactional(rollbackFor = Exception.class)
    public void setRecipeGrants(String roleCode, RoleRecipeGrantRequest req) {
        accessGuard.requireConsole(Permission.ROLE_MANAGE);
        requireRole(roleCode);
        List<Long> manageIds = normalizeIds(req == null ? null : req.getManageRecipeIds());
        List<Long> useIds = normalizeIds(req == null ? null : req.getUseRecipeIds());
        // 管理隐含使用：在两组的交集中保留管理行，避免同一角色同一配方落两行
        useIds.removeAll(manageIds);
        requireRecipesExist(manageIds, useIds);

        recipeGrantMapper.delete(new QueryWrapper<RecipeGrant>()
                .eq("principal_type", RecipeGrant.TYPE_ROLE)
                .eq("principal_id", roleCode));
        LocalDateTime now = LocalDateTime.now();
        manageIds.forEach(id -> insertRoleGrant(id, roleCode, RecipeGrant.PERM_MANAGE, now));
        useIds.forEach(id -> insertRoleGrant(id, roleCode, RecipeGrant.PERM_USE, now));
        log.info("[RBAC] 角色 {} 配方授权已更新：管理 {} 条 / 使用 {} 条", roleCode, manageIds.size(), useIds.size());
    }

    /** 该角色现有的配方权限；同一配方两行都在时按管理（隐含使用）算。 */
    private Map<Long, String> roleGrantsOf(String roleCode) {
        Map<Long, String> result = new HashMap<>();
        List<RecipeGrant> grants = recipeGrantMapper.selectList(new QueryWrapper<RecipeGrant>()
                .eq("principal_type", RecipeGrant.TYPE_ROLE)
                .eq("principal_id", roleCode));
        if (grants == null) {
            return result;
        }
        for (RecipeGrant grant : grants) {
            if (grant == null || grant.getRecipeId() == null) {
                continue;
            }
            if (RecipeGrant.PERM_MANAGE.equals(grant.getPermission())) {
                result.put(grant.getRecipeId(), RecipeGrant.PERM_MANAGE);
            } else {
                result.putIfAbsent(grant.getRecipeId(), RecipeGrant.PERM_USE);
            }
        }
        return result;
    }

    private void insertRoleGrant(Long recipeId, String roleCode, String permission, LocalDateTime now) {
        RecipeGrant grant = new RecipeGrant();
        grant.setRecipeId(recipeId);
        grant.setPrincipalType(RecipeGrant.TYPE_ROLE);
        grant.setPrincipalId(roleCode);
        grant.setPermission(permission);
        grant.setCreateTime(now);
        recipeGrantMapper.insert(grant);
    }

    /** 提交前校验配方都存在：配了不存在的 id 会写出一条永远命中不了的授权行，排查成本很高。 */
    private void requireRecipesExist(List<Long> manageIds, List<Long> useIds) {
        if (manageIds.isEmpty() && useIds.isEmpty()) {
            return;
        }
        List<Long> all = new ArrayList<>(manageIds);
        all.addAll(useIds);
        long found = recipeMapper.selectCount(new QueryWrapper<Recipe>().in("id", all));
        if (found != all.size()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "存在不存在的配方：" + all);
        }
    }

    private static List<Long> normalizeIds(List<Long> ids) {
        List<Long> result = new ArrayList<>();
        if (ids == null) {
            return result;
        }
        for (Long id : ids) {
            if (id != null && !result.contains(id)) {
                result.add(id);
            }
        }
        return result;
    }

    public List<PermissionVO> listPermissions() {
        accessGuard.requireConsole(Permission.PERMISSION_LIST);
        List<PermissionVO> permissions = roleMapper.listPermissions();
        permissions.forEach(this::enrichPermission);
        return permissions;
    }

    /**
     * 权限点分页列表（管控端「权限管理」表格使用）。
     *
     * <p>仍保留 {@link #listPermissions()} 的整表查询：角色分配权限对话框需要一次拿到
     * 全部权限点渲染勾选框，不能只给一页。
     */
    public PageResult<PermissionVO> pagePermissions(PermissionQueryCondition cond) {
        accessGuard.requireConsole(Permission.PERMISSION_LIST);
        cond.validate();
        int offset = (cond.page() - 1) * cond.size();
        String keyword = cond.normalizedKeyword();
        List<PermissionVO> rows = roleMapper.selectPermissionsPage(keyword, offset, cond.size());
        long total = roleMapper.countPermissionsPage(keyword);
        rows.forEach(this::enrichPermission);
        return new PageResult<>(rows, total, cond.page(), cond.size());
    }

    private void enrichPermission(PermissionVO vo) {
        vo.setRoles(roleMapper.listRolesOfPermission(vo.getPermissionCode()));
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
        vo.setMenus(menuMapper.listMenuCodesByRole(roleCode));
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
