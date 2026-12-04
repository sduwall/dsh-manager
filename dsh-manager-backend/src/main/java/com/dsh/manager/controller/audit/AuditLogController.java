package com.dsh.manager.controller.audit;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.annotation.ReadOnlyApi;
import com.dsh.manager.config.AuditProperties;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.vo.AuditLogVO;
import com.dsh.manager.service.audit.AuditCsv;
import com.dsh.manager.service.audit.AuditService;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 审计日志查询（只读，不提供删除/修改——审计就该是 append-only）。
 *
 * <p>所有非 GET 的 /api 请求都会由 {@link com.dsh.manager.service.audit.AuditFilter} 自动落一条，
 * 这里只是把记录翻出来给有 {@code audit:log:view} 的人看。
 *
 * <p>三条读路径：{@code /page} 分页（页面用）、{@code /export} 导出 CSV（留证用）、
 * {@code /mine} 我的操作记录（任何登录用户看自己，不需要审计查看权限）。
 */
@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
public class AuditLogController {

    private final AuditService auditService;
    private final AccessGuard accessGuard;
    private final AuditProperties auditProperties;

    @ReadOnlyApi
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

    /** 分页：审计表只增不减，页面必须能翻页而不是只能看最近 200 条。 */
    @ReadOnlyApi
    @GetMapping("/page")
    public ApiResult<PageResult<AuditLogVO>> page(
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String operator,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime from,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime to,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        accessGuard.require(Permission.AUDIT_LOG_VIEW);
        return ApiResult.success(auditService.page(module, action, result, operator, keyword,
                from, to, page, size));
    }

    /** 我的操作记录：只看自己，任何登录用户都可以。 */
    @ReadOnlyApi
    @GetMapping("/mine")
    public ApiResult<List<AuditLogVO>> mine(@RequestParam(defaultValue = "50") int limit) {
        OidcPrincipal principal = AuthContext.require();
        return ApiResult.success(auditService.listByOperator(principal.sub(), limit));
    }

    /**
     * 导出 CSV（带 BOM，Excel 直接双击不乱码）。
     *
     * <p>两种口径：
     * <ul>
     *   <li>{@code ids} 为空 —— 按筛选条件导出全部（受 {@code audit.export-max-rows} 限制）；</li>
     *   <li>{@code ids} 有值 —— 只导出页面勾选的这几条，勾选即最终口径，忽略筛选条件。</li>
     * </ul>
     * 两条入口共用 {@link AuditCsv} 渲染，保证表头与转义一致。
     *
     * <p>导出是一次性大查询，所以限制最大行数；超过上限请缩小时间范围 / 分批勾选，
     * 避免把库拖死。
     */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String result,
            @RequestParam(required = false) String operator,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime from,
            @RequestParam(required = false)
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime to,
            @RequestParam(required = false) List<Long> ids) {
        accessGuard.require(Permission.AUDIT_LOG_VIEW);
        int maxRows = auditProperties.getExportMaxRows();
        List<AuditLogVO> rows = (ids == null || ids.isEmpty())
                ? auditService.exportRows(module, action, result, operator, keyword, from, to, maxRows)
                : auditService.exportByIds(ids, maxRows);
        byte[] out = AuditCsv.toBytes(rows);
        String prefix = (ids == null || ids.isEmpty()) ? "audit" : "audit-selected";
        String filename = prefix + "-" + LocalDateTime.now().toString().replace(':', '-') + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(out);
    }

    @GetMapping("/{id}")
    public ApiResult<AuditLogVO> detail(@PathVariable Long id) {
        accessGuard.require(Permission.AUDIT_LOG_VIEW);
        return ApiResult.success(auditService.detail(id));
    }
}
