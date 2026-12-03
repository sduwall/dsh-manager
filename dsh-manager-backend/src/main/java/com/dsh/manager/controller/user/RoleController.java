package com.dsh.manager.controller.user;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.dto.RoleMenusRequest;
import com.dsh.manager.domain.dto.RolePermissionsRequest;
import com.dsh.manager.domain.dto.RoleQueryCondition;
import com.dsh.manager.domain.dto.RoleRecipeGrantRequest;
import com.dsh.manager.domain.dto.RoleSaveRequest;
import com.dsh.manager.domain.vo.RoleRecipeGrantVO;
import com.dsh.manager.domain.vo.RoleVO;
import com.dsh.manager.service.user.RoleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import com.dsh.manager.common.annotation.ReadOnlyApi;

/** 角色管理端点：AuthFilter 默认拒绝策略下自动受保护，且仅管控端可调用，读写权限由 RoleService 判定。 */
@RestController
@RequestMapping("/api/v1/roles")
@RequiredArgsConstructor
public class RoleController {

    private final RoleService roleService;

    /** 全量角色列表（不分页）：仅 role:list，供需要一次拿全的场景使用。 */
    @GetMapping("/list")
    public ApiResult<List<RoleVO>> list() {
        return ApiResult.success(roleService.listRoles());
    }

    /** 角色分页列表：管控端「角色管理」表格使用，仅 role:list。 */
    @ReadOnlyApi
    @PostMapping("/page")
    public ApiResult<PageResult<RoleVO>> page(@RequestBody(required = false) RoleQueryCondition cond) {
        return ApiResult.success(roleService.pageRoles(cond == null ? new RoleQueryCondition() : cond));
    }

    @PostMapping("/create")
    public ApiResult<RoleVO> create(@Valid @RequestBody RoleSaveRequest req) {
        return ApiResult.success(roleService.createRole(req));
    }

    @PostMapping("/update/{roleCode}")
    public ApiResult<RoleVO> update(@PathVariable String roleCode, @Valid @RequestBody RoleSaveRequest req) {
        return ApiResult.success(roleService.updateRole(roleCode, req));
    }

    @PostMapping("/delete/{roleCode}")
    public ApiResult<Void> delete(@PathVariable String roleCode) {
        roleService.deleteRole(roleCode);
        return ApiResult.success();
    }

    /** 覆盖式分配角色权限。 */
    @PostMapping("/permissions/{roleCode}")
    public ApiResult<RoleVO> setPermissions(@PathVariable String roleCode,
                                           @RequestBody RolePermissionsRequest req) {
        return ApiResult.success(roleService.setPermissions(roleCode, req));
    }

    /** 覆盖式分配角色关联的菜单。菜单树继承在计算可见菜单时展开。 */
    @PostMapping("/menus/{roleCode}")
    public ApiResult<RoleVO> setMenus(@PathVariable String roleCode,
                                      @RequestBody RoleMenusRequest req) {
        return ApiResult.success(roleService.setMenus(roleCode, req.getMenuCodes()));
    }

    /**
     * 角色视角的配方授权：全部配方 + 该角色在其上的权限（null=未授权）。
     *
     * <p>读走 {@code role:list}、写走 {@code role:manage}：配方按条授权仍属于 RBAC 配置，
     * 由角色管理员维护；而「给某个配方选角色」的入口仍留在配方页，两侧改的都是
     * {@code tbl_recipe_grant} 的 ROLE 行，读同一份结果。
     */
    @GetMapping("/recipe-grants/{roleCode}")
    public ApiResult<List<RoleRecipeGrantVO>> listRecipeGrants(@PathVariable String roleCode) {
        return ApiResult.success(roleService.listRecipeGrants(roleCode));
    }

    /** 覆盖式设置角色 ↔ 配方授权（管理隐含使用；只改该角色的行）。 */
    @PostMapping("/recipe-grants/{roleCode}")
    public ApiResult<Void> setRecipeGrants(@PathVariable String roleCode,
                                           @RequestBody RoleRecipeGrantRequest req) {
        roleService.setRecipeGrants(roleCode, req);
        return ApiResult.success();
    }
}
