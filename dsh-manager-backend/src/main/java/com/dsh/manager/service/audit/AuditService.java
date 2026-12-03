package com.dsh.manager.service.audit;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.entity.AuditLog;
import com.dsh.manager.domain.vo.AuditLogVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.AuditLogMapper;
import lombok.RequiredArgsConstructor;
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
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogMapper auditLogMapper;

    /** 记录一条审计；任何异常都吞掉，绝不能因为审计失败把业务请求打挂。 */
    public void record(AuditLog entry) {
        try {
            if (entry.getCreateTime() == null) {
                entry.setCreateTime(LocalDateTime.now());
            }
            auditLogMapper.insert(entry);
        } catch (Exception e) {
            log.warn("[Audit] 写审计失败（不影响业务）：{} {}", entry.getRequestMethod(),
                    entry.getRequestUri(), e);
        }
    }

    public List<AuditLogVO> list(String module, String action, String result,
                                 String operator, String keyword,
                                 LocalDateTime from, LocalDateTime to, int limit) {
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
        qw.orderByDesc("id");
        qw.last("LIMIT " + Math.max(1, Math.min(limit <= 0 ? 200 : limit, 500)));
        List<AuditLogVO> out = new ArrayList<>();
        for (AuditLog row : auditLogMapper.selectList(qw)) {
            out.add(toVO(row));
        }
        return out;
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
