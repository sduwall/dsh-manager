package com.dsh.manager.controller.workspace;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.WorkspaceRequest;
import com.dsh.manager.domain.vo.WorkspaceOptionsVO;
import com.dsh.manager.domain.vo.WorkspaceVO;
import com.dsh.manager.service.auth.AuthContext;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 工作台目录维护接口（管控端）。
 *
 * <p>路径前缀 {@code /api/v1/workspace}。读列表按当前用户的工作台授权过滤：
 * 全局 workspace:manage 可见全部，使用授权只能查看；写操作要求对该工作台有管理权。
 * 授权编辑器候选由 {@code /options} 提供，图标经 {@code /icon} 上传并归一化。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/workspace")
@RequiredArgsConstructor
public class WorkspaceController {

    private final WorkspaceService workspaceService;

    /** 管理列表：当前用户可见的工作台（全状态），带 canManage / canUse。 */
    @GetMapping("/list")
    public ApiResult<List<WorkspaceVO>> list() {
        return ApiResult.success(workspaceService.listForConsole(AuthContext.require()));
    }

    /** 授权编辑器候选：角色编码 + 用户 sub/名称。 */
    @GetMapping("/options")
    public ApiResult<WorkspaceOptionsVO> options() {
        return ApiResult.success(workspaceService.options(AuthContext.require()));
    }

    /** 上传图标：返回 64x64 PNG base64，由新增/编辑接口随工作台保存。 */
    @PostMapping("/icon")
    public ApiResult<String> uploadIcon(@RequestParam("file") MultipartFile file) {
        return ApiResult.success(workspaceService.uploadIcon(AuthContext.require(), file));
    }

    @PostMapping
    public ApiResult<WorkspaceVO> create(@RequestBody WorkspaceRequest req) {
        return ApiResult.success(workspaceService.save(req, AuthContext.require()));
    }

    @PutMapping
    public ApiResult<WorkspaceVO> update(@RequestBody WorkspaceRequest req) {
        return ApiResult.success(workspaceService.save(req, AuthContext.require()));
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        workspaceService.delete(id, AuthContext.require());
        return ApiResult.success();
    }
}
