package com.dsh.manager.controller.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.vo.WorkspaceVO;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.workspace.WorkspaceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 客户端工作台目录只读接口。
 *
 * <p>路径 {@code GET /api/v1/capability/workspace/list} 刻意落在桌面端
 * {@code cloud_capability_get} 的 {@code /api/v1/capability} 白名单内，
 * 桌面端无需改 Rust 即可拉取；受 AuthFilter 默认全量鉴权保护，
 * 仅返回上架工作台，按 sort_order 升序。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/capability/workspace")
@RequiredArgsConstructor
public class WorkspaceCatalogController {

    private final WorkspaceService workspaceService;

    @GetMapping("/list")
    public ApiResult<List<WorkspaceVO>> list() {
        return ApiResult.success(workspaceService.listPublished(AuthContext.require()));
    }
}
