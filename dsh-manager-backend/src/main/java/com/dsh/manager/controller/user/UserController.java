package com.dsh.manager.controller.user;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.BatchUserRolesRequest;
import com.dsh.manager.domain.dto.BatchUserStatusRequest;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.dto.UserQueryCondition;
import com.dsh.manager.domain.dto.UserUpdateRequest;
import com.dsh.manager.domain.vo.UserVO;
import com.dsh.manager.service.user.UserService;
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

/**
 * 用户管理端点（{@code /api/v1/users}）：AuthFilter 默认拒绝策略下自动受保护；
 * 管理动作另需管控端 token，详见 {@link UserService}。
 *
 * <p>接口本身只做参数绑定，授权全部在 UserService 里按权限点判定：
 * 缺权限返回业务码 40301，用户不存在 40405，重名 40902。
 * 匿名注册另见 {@link RegisterController}。
 */
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /** 所有用户列表（分页）：仅 user:list。 */
    @ReadOnlyApi
    @PostMapping("/list")
    public ApiResult<PageResult<UserVO>> list(@RequestBody(required = false) UserQueryCondition cond) {
        return ApiResult.success(userService.list(cond == null ? new UserQueryCondition() : cond));
    }

    /** 当前登录用户资料：user:read:self。 */
    @GetMapping("/me")
    public ApiResult<UserVO> me() {
        return ApiResult.success(userService.me());
    }

    /** 指定用户详情：查自己 user:read:self，查别人 user:read:any。 */
    @GetMapping("/detail/{sub}")
    public ApiResult<UserVO> detail(@PathVariable String sub) {
        return ApiResult.success(userService.detail(sub));
    }

    /** 更新用户：普通用户仅限自己，管理他人需 user:update:any。 */
    @PostMapping("/update/{sub}")
    public ApiResult<UserVO> update(@PathVariable String sub, @Valid @RequestBody UserUpdateRequest req) {
        return ApiResult.success(userService.update(sub, req));
    }

    /** 删除用户：仅 user:delete。 */
    @PostMapping("/delete/{sub}")
    public ApiResult<Void> delete(@PathVariable String sub) {
        userService.delete(sub);
        return ApiResult.success();
    }

    /** 批量启用/停用：用户列表勾选多行后一次提交，仅 user:update:any。 */
    @PostMapping("/batch-status")
    public ApiResult<Integer> batchStatus(@RequestBody BatchUserStatusRequest req) {
        return ApiResult.success(userService.batchSetEnabled(req));
    }

    /** 批量追加角色：不清空原有角色，仅 user:update:any。 */
    @PostMapping("/batch-roles")
    public ApiResult<Integer> batchRoles(@RequestBody BatchUserRolesRequest req) {
        return ApiResult.success(userService.batchGrantRoles(req));
    }

    /** 可分配角色下拉：需具备列表或管理权限。 */
    @GetMapping("/roles")
    public ApiResult<List<String>> roles() {
        return ApiResult.success(userService.listAssignableRoles());
    }
}
