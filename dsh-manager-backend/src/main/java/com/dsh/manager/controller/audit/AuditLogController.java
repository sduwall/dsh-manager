package com.dsh.manager.controller.audit;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.vo.AuditLogVO;
import com.dsh.manager.service.audit.AuditService;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.Permission;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 审计日志查询（只读，不提供删除/修改——审计就该是 append-only）。
 *
 * <p>所有非 GET 的 /api 请求都会由 {@link com.dsh.manager.service.audit.AuditFilter} 自动落一条，
 * 这里只是把记录翻出来给有 {@code audit:log:view} 的人看。
 */
@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
public class AuditLogController {

    private final AuditService auditService;
    private final AccessGuard accessGuard;

    @GetMapping("/list")
    public ApiResult<List<AuditLogVO>> list(
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String operator,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime from,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime to,
            @RequestParam(defaultValue = "200") int limit) {
        accessGuard.require(Permission.AUDIT_LOG_VIEW);
        return ApiResult.success(auditService.list(module, action, result, operator, keyword, from, to, limit));
    }

    @GetMapping("/{id}")
    public ApiResult<AuditLogVO> detail(@PathVariable Long id) {
        accessGuard.require(Permission.AUDIT_LOG_VIEW);
        return ApiResult.success(auditService.detail(id));
    }
}
