package com.dsh.manager.controller.user;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.PermissionUpdateRequest;
import com.dsh.manager.domain.vo.PermissionVO;
import com.dsh.manager.service.user.RoleService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 权限点端点：AuthFilter 默认拒绝策略下自动受保护，且仅管控端可调用。
 *
 * <p>只提供列表与显示名/说明编辑：permission_code 是代码常量契约，运行时增删会让
 * 接口鉴权与数据不一致，新增权限点需发版时同步 DDL 与 Permission 常量。
 */
@RestController
@RequestMapping("/api/v1/permissions")
@RequiredArgsConstructor
public class PermissionController {

    private final RoleService roleService;

    @GetMapping("/list")
    public ApiResult<List<PermissionVO>> list() {
        return ApiResult.success(roleService.listPermissions());
    }

    @PostMapping("/update")
    public ApiResult<PermissionVO> update(@Valid @RequestBody PermissionUpdateRequest req) {
        return ApiResult.success(roleService.updatePermission(req.getPermissionCode(), req));
    }
}
