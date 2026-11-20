package com.dsh.manager.controller.workspace;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.WorkspaceRequest;
import com.dsh.manager.domain.vo.WorkspaceVO;
import com.dsh.manager.service.workspace.WorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 工作台目录维护接口（管控端）。
 *
 * <p>路径前缀 {@code /api/v1/workspace}，全部写操作及管理列表在
 * {@code WorkspaceService} 内经 {@code AccessGuard.requireConsole(workspace:manage)} 校验：
 * 需同时具备权限点且来自管控端 OIDC client。桌面客户端无法调用。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/workspace")
@RequiredArgsConstructor
public class WorkspaceController {

    private final WorkspaceService workspaceService;

    /** 管理列表（全状态）。 */
    @GetMapping("/list")
    public ApiResult<List<WorkspaceVO>> list() {
        return ApiResult.success(workspaceService.listAll());
    }

    @PostMapping
    public ApiResult<WorkspaceVO> create(@RequestBody WorkspaceRequest req) {
        return ApiResult.success(workspaceService.save(req));
    }

    @PutMapping
    public ApiResult<WorkspaceVO> update(@RequestBody WorkspaceRequest req) {
        return ApiResult.success(workspaceService.save(req));
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        workspaceService.delete(id);
        return ApiResult.success();
    }
}
