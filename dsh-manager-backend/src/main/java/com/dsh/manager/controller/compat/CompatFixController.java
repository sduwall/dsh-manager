package com.dsh.manager.controller.compat;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.CompatFixReviewRequest;
import com.dsh.manager.domain.dto.CompatFixSubmitRequest;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.vo.CompatFixVO;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.compat.CompatFixService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 版本修正工单接口：客户端只上报/查询/撤单，写入必须管理员批准。
 *
 * <p>权限分成两段：客户端段不做 OIDC 鉴权（桌面端本来就没有管控端账号，靠 clientId
 * 标识自己，口径与目录下载/会话上报一致）；管控端段要求 {@code compat:fix:review}，
 * 也就是「谁都不能自己改，必须有个有审核权的人点头」。
 */
@RestController
@RequestMapping("/api/v1/compat/fix-request")
@RequiredArgsConstructor
public class CompatFixController {

    private final CompatFixService fixService;
    private final AccessGuard accessGuard;

    // ===== 客户端 =====

    /** 上报版本不兼容（同一台机器同一问题只开一张工单，重复上报累加次数）。 */
    @PostMapping("/report")
    public ApiResult<CompatFixVO> report(@RequestBody CompatFixSubmitRequest req) {
        return ApiResult.success(fixService.submit(req));
    }

    /** 查该目标最近一张工单，客户端据此显示「已上报 / 待审核 / 已生效 / 已驳回」。 */
    @GetMapping("/mine")
    public ApiResult<CompatFixVO> mine(@RequestParam String targetType,
                                       @RequestParam String targetCode) {
        return ApiResult.success(fixService.findLatestForClient(targetType, targetCode));
    }

    /**
     * 本机上报过的工单（分页，按 clientId 认设备）。
     *
     * <p>客户端「我的版本修正工单」面板的数据源：一次只取一页，避免设备上历史工单多时
     * 一屏拉几百条。{@code status} 传 ALL 或不传表示全部状态。
     */
    @GetMapping("/mine/page")
    public ApiResult<PageResult<CompatFixVO>> minePage(@RequestParam String clientId,
                                                       @RequestParam(required = false) String status,
                                                       @RequestParam(defaultValue = "1") int page,
                                                       @RequestParam(defaultValue = "10") int size) {
        return ApiResult.success(fixService.pageMine(clientId, status, page, size));
    }

    /** 客户端撤单（例如已自行升级了运行时）。 */
    @PostMapping("/{id}/withdraw")
    public ApiResult<CompatFixVO> withdraw(@PathVariable Long id,
                                           @RequestParam(required = false) String clientId) {
        return ApiResult.success(fixService.withdraw(id, clientId));
    }

    // ===== 管控端（需 compat:fix:review） =====

    /** 待审核数量：侧边栏「版本修正审核」红色角标数据源。 */
    @GetMapping("/pending-count")
    public ApiResult<Long> pendingCount() {
        accessGuard.require(Permission.COMPAT_FIX_REVIEW);
        return ApiResult.success(fixService.countPending());
    }

    @GetMapping("/list")
    public ApiResult<List<CompatFixVO>> list(@RequestParam(required = false) String status,
                                             @RequestParam(required = false) String targetType,
                                             @RequestParam(required = false) String keyword,
                                             @RequestParam(defaultValue = "200") int limit) {
        accessGuard.require(Permission.COMPAT_FIX_REVIEW);
        return ApiResult.success(fixService.list(status, targetType, keyword, limit));
    }

    @GetMapping("/{id}")
    public ApiResult<CompatFixVO> detail(@PathVariable Long id) {
        accessGuard.require(Permission.COMPAT_FIX_REVIEW);
        return ApiResult.success(fixService.detail(id));
    }

    /** 批准（立即生效）或驳回（不改数据）。 */
    @PostMapping("/{id}/review")
    public ApiResult<CompatFixVO> review(@PathVariable Long id,
                                         @RequestBody CompatFixReviewRequest req) {
        return ApiResult.success(fixService.review(id, req, accessGuard.require(Permission.COMPAT_FIX_REVIEW)));
    }

    /** 生效失败重试（不改审批人）。 */
    @PostMapping("/{id}/apply")
    public ApiResult<CompatFixVO> apply(@PathVariable Long id) {
        return ApiResult.success(fixService.retryApply(id, accessGuard.require(Permission.COMPAT_FIX_REVIEW)));
    }
}
