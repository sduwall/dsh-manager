package com.dsh.manager.controller.user;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.RolePermissionsRequest;
import com.dsh.manager.domain.dto.RoleSaveRequest;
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

/** 角色管理端点：AuthFilter 默认拒绝策略下自动受保护，且仅管控端可调用，读写权限由 RoleService 判定。 */
@RestController
@RequestMapping("/api/v1/roles")
@RequiredArgsConstructor
public class RoleController {

    private final RoleService roleService;

    @GetMapping("/list")
    public ApiResult<List<RoleVO>> list() {
        return ApiResult.success(roleService.listRoles());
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
}
