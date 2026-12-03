package com.dsh.manager.controller.audit;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.annotation.ReadOnlyApi;
import com.dsh.manager.config.AuditProperties;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.vo.AuditLogVO;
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
     * <p>导出是一次性大查询，所以限制最大行数（{@code audit.export-max-rows}）；
     * 超过上限请缩小时间范围后分次导出，避免把库拖死。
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
            @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime to) {
        accessGuard.require(Permission.AUDIT_LOG_VIEW);
        List<AuditLogVO> rows = auditService.exportRows(module, action, result, operator, keyword,
                from, to, auditProperties.getExportMaxRows());
        StringBuilder sb = new StringBuilder();
        sb.append("时间,模块,动作,目标,操作人,来源,方法,路径,结果,耗时(ms),HTTP状态,失败原因\n");
        for (AuditLogVO row : rows) {
            sb.append(csv(row.getCreateTime() == null ? "" : row.getCreateTime().toString())).append(',')
              .append(csv(row.getModuleLabel())).append(',')
              .append(csv(row.getActionLabel())).append(',')
              .append(csv(row.getTargetHint())).append(',')
              .append(csv(row.getOperatorName())).append(',')
              .append(csv(row.getActorType())).append(',')
              .append(csv(row.getRequestMethod())).append(',')
              .append(csv(row.getRequestUri())).append(',')
              .append(csv(row.getResult())).append(',')
              .append(row.getDurationMs() == null ? "" : row.getDurationMs()).append(',')
              .append(row.getHttpStatus() == null ? "" : row.getHttpStatus()).append(',')
              .append(csv(row.getErrorMessage())).append('\n');
        }
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] body = sb.toString().getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, out, 0, bom.length);
        System.arraycopy(body, 0, out, bom.length, body.length);
        String filename = "audit-" + LocalDateTime.now().toString().replace(':', '-') + ".csv";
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

    /** CSV 字段转义：含逗号/引号/换行时加引号，内部引号翻倍。 */
    private static String csv(String value) {
        if (value == null) {
            return "";
        }
        boolean needQuote = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0;
        String escaped = value.replace("\"", "\"\"");
        return needQuote ? "\"" + escaped + "\"" : escaped;
    }
}
