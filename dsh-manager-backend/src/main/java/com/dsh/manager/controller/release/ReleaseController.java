package com.dsh.manager.controller.release;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.dto.ReleaseQueryCondition;
import com.dsh.manager.domain.dto.ReleaseSaveRequest;
import com.dsh.manager.domain.vo.ReleaseNoteVO;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.release.ReleaseNoteService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.dsh.manager.common.annotation.ReadOnlyApi;

/**
 * 【设置 - 版本情况】版本发布说明接口。
 *
 * <p>统一使用 POST，操作类型体现在 URL 路径上；挂在 {@code /api/v1/client/} 前缀下
 * 复用 AuthFilter 的静态 Token 鉴权。
 *
 * <p>列表默认只返回已发布版本（面向展示端）；管理端传 {@code includeDraft=true}
 * 可查看草稿与已下线版本。所有已登录用户均可查看；新增/编辑/发布/下线/删除需
 * {@code release:record:manage}。写操作后主动失效最新版本缓存（集群各实例即时可见）。
 */
@RestController
@RequestMapping("/api/v1/client/release")
@RequiredArgsConstructor
public class ReleaseController {

    private final ReleaseNoteService releaseNoteService;
    private final AccessGuard accessGuard;

    /** 版本列表（分页，按版本号倒序；默认仅已发布）。 */
    @ReadOnlyApi
    @PostMapping("/list")
    public ApiResult<PageResult<ReleaseNoteVO>> list(@RequestBody(required = false) ReleaseQueryCondition cond) {
        return ApiResult.success(releaseNoteService.list(cond == null ? new ReleaseQueryCondition() : cond));
    }

    /** 最新版本（前端红点检测；无已发布版本时 data 为 null）。 */
    @ReadOnlyApi
    @PostMapping("/latest")
    public ApiResult<ReleaseNoteVO> latest() {
        return ApiResult.success(releaseNoteService.latest());
    }

    /** 版本详情。 */
    @ReadOnlyApi
    @PostMapping("/detail/{id}")
    public ApiResult<ReleaseNoteVO> detail(@PathVariable Long id) {
        return ApiResult.success(releaseNoteService.detail(id));
    }

    /** 新增版本（publishNow=true 立即发布，否则存草稿）。 */
    @PostMapping("/create")
    public ApiResult<ReleaseNoteVO> create(@Valid @RequestBody ReleaseSaveRequest req) {
        accessGuard.require(Permission.RELEASE_RECORD_MANAGE);
        return ApiResult.success(releaseNoteService.create(req));
    }

    /** 编辑版本（已发布版本编辑后保持发布态）。 */
    @PostMapping("/update/{id}")
    public ApiResult<ReleaseNoteVO> update(@PathVariable Long id, @Valid @RequestBody ReleaseSaveRequest req) {
        accessGuard.require(Permission.RELEASE_RECORD_MANAGE);
        return ApiResult.success(releaseNoteService.update(id, req));
    }

    /** 发布版本（幂等）。 */
    @PostMapping("/publish/{id}")
    public ApiResult<ReleaseNoteVO> publish(@PathVariable Long id) {
        accessGuard.require(Permission.RELEASE_RECORD_MANAGE);
        return ApiResult.success(releaseNoteService.publish(id));
    }

    /** 下线版本。 */
    @PostMapping("/offline/{id}")
    public ApiResult<ReleaseNoteVO> offline(@PathVariable Long id) {
        accessGuard.require(Permission.RELEASE_RECORD_MANAGE);
        return ApiResult.success(releaseNoteService.offline(id));
    }

    /** 逻辑删除版本。 */
    @PostMapping("/delete/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        accessGuard.require(Permission.RELEASE_RECORD_MANAGE);
        releaseNoteService.delete(id);
        return ApiResult.success();
    }
}
