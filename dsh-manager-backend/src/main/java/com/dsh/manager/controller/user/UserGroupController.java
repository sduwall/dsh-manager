package com.dsh.manager.controller.user;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.annotation.ReadOnlyApi;
import com.dsh.manager.domain.dto.UserGroupMembersRequest;
import com.dsh.manager.domain.dto.UserGroupSaveRequest;
import com.dsh.manager.domain.vo.UserGroupVO;
import com.dsh.manager.service.user.UserGroupService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 人员分组端点（{@code /api/v1/user-groups}）：查看需 user:list，
 * 维护分组与成员需 user:update:any（授权在 Service 内判定）。
 */
@RestController
@RequestMapping("/api/v1/user-groups")
@RequiredArgsConstructor
public class UserGroupController {

    private final UserGroupService userGroupService;

    @ReadOnlyApi
    @GetMapping
    public ApiResult<List<UserGroupVO>> list() {
        return ApiResult.success(userGroupService.list());
    }

    @PostMapping("/create")
    public ApiResult<UserGroupVO> create(@Valid @RequestBody UserGroupSaveRequest req) {
        return ApiResult.success(userGroupService.create(req));
    }

    @PostMapping("/update/{id}")
    public ApiResult<UserGroupVO> update(@PathVariable Long id, @Valid @RequestBody UserGroupSaveRequest req) {
        return ApiResult.success(userGroupService.update(id, req));
    }

    @PostMapping("/delete/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        userGroupService.delete(id);
        return ApiResult.success();
    }

    @ReadOnlyApi
    @GetMapping("/{id}/members")
    public ApiResult<List<String>> members(@PathVariable Long id) {
        return ApiResult.success(userGroupService.members(id));
    }

    /** 整体覆盖成员，返回实际写入人数。 */
    @PostMapping("/{id}/members")
    public ApiResult<Integer> setMembers(@PathVariable Long id,
                                         @RequestBody(required = false) UserGroupMembersRequest req) {
        return ApiResult.success(userGroupService.setMembers(id, req == null ? null : req.getSubs()));
    }
}
