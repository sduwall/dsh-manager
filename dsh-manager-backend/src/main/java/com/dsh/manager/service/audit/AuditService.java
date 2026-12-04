package com.dsh.manager.service.audit;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.AuditLog;
import com.dsh.manager.domain.vo.AuditLogVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.AuditLogMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 审计日志：写入是旁路（失败只告警），查询是管控端只读能力。
 *
 * <p>写入用独立的一次 insert，不参与业务事务：业务回滚时审计仍要留下「有人试过」的痕迹
 * （比如管理员改了非法区间被拒），这正是审计与业务日志的区别。
 *
 * <p>2026-12 起写入改由 {@link AsyncAuditWriter} 承载（有界队列 + 批量落库），
 * 这里只保留「补时间戳 + 交给写入器」；查询侧新增分页、导出与保留期清理。
 */
@Slf4j
@Service
public class AuditService {

    private final AuditLogMapper auditLogMapper;
    private final AsyncAuditWriter writer;

    public AuditService(AuditLogMapper auditLogMapper, AsyncAuditWriter writer) {
        this.auditLogMapper = auditLogMapper;
        this.writer = writer;
    }

    /** 记录一条审计；任何异常都吞掉，绝不能因为审计失败把业务请求打挂。 */
    public void record(AuditLog entry) {
        if (entry.getCreateTime() == null) {
            entry.setCreateTime(LocalDateTime.now());
        }
        writer.write(entry);
    }

    // ===== 查询 =====

    /** 兼容旧调用：最多取 limit 条（默认 200，上限 500）。 */
    public List<AuditLogVO> list(String module, String action, String result,
                                 String operator, String keyword,
                                 LocalDateTime from, LocalDateTime to, int limit) {
        QueryWrapper<AuditLog> qw = buildQuery(module, action, result, operator, keyword, from, to);
        qw.orderByDesc("id");
        qw.last("LIMIT " + Math.max(1, Math.min(limit <= 0 ? 200 : limit, 500)));
        return toVOList(auditLogMapper.selectList(qw));
    }

    /** 分页查询：审计表会一直增长，页面必须能翻到底。 */
    public PageResult<AuditLogVO> page(String module, String action, String result,
                                       String operator, String keyword,
                                       LocalDateTime from, LocalDateTime to,
                                       int page, int size) {
        int p = Math.max(1, page);
        int s = Math.max(1, Math.min(size, 200));
        QueryWrapper<AuditLog> qw = buildQuery(module, action, result, operator, keyword, from, to);
        long total = auditLogMapper.selectCount(qw);
        qw.orderByDesc("id");
        qw.last("LIMIT " + (p - 1) * s + "," + s);
        return new PageResult<>(toVOList(auditLogMapper.selectList(qw)), total, p, s);
    }

    /** 导出用：同样的筛选条件，按上限取一批（不做分页）。 */
    public List<AuditLogVO> exportRows(String module, String action, String result,
                                       String operator, String keyword,
                                       LocalDateTime from, LocalDateTime to, int maxRows) {
        QueryWrapper<AuditLog> qw = buildQuery(module, action, result, operator, keyword, from, to);
        qw.orderByDesc("id");
        qw.last("LIMIT " + Math.max(1, Math.min(maxRows, 50000)));
        return toVOList(auditLogMapper.selectList(qw));
    }

    /**
     * 导出用：按页面勾选的 id 精确取，不套筛选条件（勾选就是最终口径）。
     *
     * <p>上限与「导出全部」同源（{@code audit.export-max-rows}）：超过就明确拒绝，
     * 不静默截断——拿出去的 CSV 少了几行，比导出失败更难发现。
     */
    public List<AuditLogVO> exportByIds(List<Long> ids, int maxRows) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Long> picked = ids.stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        int limit = Math.max(1, Math.min(maxRows, 50000));
        if (picked.size() > limit) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "一次最多导出 " + limit + " 条，请分批勾选后再导出");
        }
        QueryWrapper<AuditLog> qw = new QueryWrapper<>();
        qw.in("id", picked);
        qw.orderByDesc("id");
        return toVOList(auditLogMapper.selectList(qw));
    }

    /** 我的操作记录：本人 sub 维度，不需要审计查看权限（只看自己）。 */
    public List<AuditLogVO> listByOperator(String operatorSub, int limit) {
        if (operatorSub == null || operatorSub.isBlank()) {
            return List.of();
        }
        QueryWrapper<AuditLog> qw = new QueryWrapper<>();
        qw.eq("operator_sub", operatorSub);
        qw.orderByDesc("id");
        qw.last("LIMIT " + Math.max(1, Math.min(limit <= 0 ? 50 : limit, 200)));
        return toVOList(auditLogMapper.selectList(qw));
    }

    public AuditLogVO detail(Long id) {
        AuditLog row = id == null ? null : auditLogMapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "审计记录不存在");
        }
        return toVO(row);
    }

    public long count() {
        Long n = auditLogMapper.selectCount(new QueryWrapper<>());
        return n == null ? 0 : n;
    }

    /** 保留期清理：删除早于 cutoff 的记录，返回删除条数。 */
    public int purgeBefore(LocalDateTime cutoff) {
        if (cutoff == null) {
            return 0;
        }
        QueryWrapper<AuditLog> qw = new QueryWrapper<>();
        qw.lt("create_time", cutoff);
        return auditLogMapper.delete(qw);
    }

    /** 近 N 分钟失败条数（运行状态页用）。 */
    public long countFailSince(LocalDateTime since) {
        QueryWrapper<AuditLog> qw = new QueryWrapper<>();
        qw.eq("result", "FAIL");
        qw.ge("create_time", since);
        Long n = auditLogMapper.selectCount(qw);
        return n == null ? 0 : n;
    }

    // ===== 内部 =====

    private QueryWrapper<AuditLog> buildQuery(String module, String action, String result,
                                              String operator, String keyword,
                                              LocalDateTime from, LocalDateTime to) {
        QueryWrapper<AuditLog> qw = new QueryWrapper<>();
        if (!isBlank(module) && !"ALL".equalsIgnoreCase(module)) {
            qw.eq("module", module.trim().toLowerCase(Locale.ROOT));
        }
        if (!isBlank(action) && !"ALL".equalsIgnoreCase(action)) {
            qw.eq("action", action.trim().toUpperCase(Locale.ROOT));
        }
        if (!isBlank(result) && !"ALL".equalsIgnoreCase(result)) {
            qw.eq("result", result.trim().toUpperCase(Locale.ROOT));
        }
        if (!isBlank(operator)) {
            qw.and(w -> w.like("operator_name", operator.trim()).or().like("operator_sub", operator.trim()));
        }
        if (!isBlank(keyword)) {
            qw.and(w -> w.like("target_hint", keyword.trim())
                    .or().like("request_uri", keyword.trim())
                    .or().like("request_body", keyword.trim()));
        }
        if (from != null) {
            qw.ge("create_time", from);
        }
        if (to != null) {
            qw.le("create_time", to);
        }
        return qw;
    }

    private List<AuditLogVO> toVOList(List<AuditLog> rows) {
        List<AuditLogVO> out = new ArrayList<>(rows.size());
        for (AuditLog row : rows) {
            out.add(toVO(row));
        }
        return out;
    }

    private AuditLogVO toVO(AuditLog row) {
        AuditLogVO vo = new AuditLogVO();
        vo.setId(row.getId());
        vo.setTraceId(row.getTraceId());
        vo.setModule(row.getModule());
        vo.setModuleLabel(row.getModuleLabel());
        vo.setAction(row.getAction());
        vo.setActionLabel(row.getActionLabel());
        vo.setTargetType(row.getTargetType());
        vo.setTargetId(row.getTargetId());
        vo.setTargetHint(row.getTargetHint());
        vo.setOperatorSub(row.getOperatorSub());
        vo.setOperatorName(row.getOperatorName());
        vo.setActorType(row.getActorType());
        vo.setClientIp(row.getClientIp());
        vo.setUserAgent(row.getUserAgent());
        vo.setRequestMethod(row.getRequestMethod());
        vo.setRequestUri(row.getRequestUri());
        vo.setRequestBody(row.getRequestBody());
        vo.setQueryString(row.getQueryString());
        vo.setResult(row.getResult());
        vo.setHttpStatus(row.getHttpStatus());
        vo.setErrorMessage(row.getErrorMessage());
        vo.setDurationMs(row.getDurationMs());
        vo.setCreateTime(row.getCreateTime());
        return vo;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
