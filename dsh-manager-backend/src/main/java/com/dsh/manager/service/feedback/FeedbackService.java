package com.dsh.manager.service.feedback;

import com.dsh.manager.common.LenientLocalDateTimeParser;
import com.dsh.manager.config.FeedbackProperties;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.domain.dto.FeedbackQueryCondition;
import com.dsh.manager.domain.dto.FeedbackSubmitRequest;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.Feedback;
import com.dsh.manager.domain.enums.FeedbackIssueType;
import com.dsh.manager.domain.enums.FeedbackSource;
import com.dsh.manager.domain.enums.FeedbackStatus;
import com.dsh.manager.domain.enums.RatingLevel;
import com.dsh.manager.domain.vo.FeedbackSubmitVO;
import com.dsh.manager.domain.vo.FeedbackSummaryVO;
import com.dsh.manager.domain.vo.FeedbackVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.FeedbackMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 【设置 - 意见反馈】反馈服务。
 *
 * <p>集群设计要点：
 * <ul>
 *   <li><b>幂等</b>：{@code fingerprint} 去重（30 分钟窗口，可配置）＋ DB 唯一索引兜底；
 *       并发写入触发 {@link DuplicateKeyException} 时回查原记录返回，不重复落库。</li>
 *   <li><b>限流</b>：统一收敛到「全局 API 限流」（{@code tbl_api_rate_limit} + 拦截器），
 *       本服务不再单独限流，默认无规则即不限流。</li>
 *   <li><b>降级</b>：IP 解析失败不阻断提交，只留空。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FeedbackService {

    private static final int MAX_CONTENT = 500;
    private static final int MAX_CONTACT = 64;
    private static final int MAX_CLIENT_VERSION = 64;
    private static final int MAX_ENV_INFO = 1000;

    private final FeedbackMapper feedbackMapper;
    private final FeedbackProperties feedbackProperties;

    /**
     * 提交反馈。
     *
     * @param req      提交内容
     * @param clientIp 客户端 IP（可为 null）
     * @return 提交回执（含幂等标记）
     */
    @Transactional(rollbackFor = Exception.class)
    public FeedbackSubmitVO submit(FeedbackSubmitRequest req, String clientIp) {
        RatingLevel level = RatingLevel.of(req.getRating());
        if (level == null) {
            throw new ParamValidateException("评分范围为 1~5: " + req.getRating());
        }

        Set<String> issueTypes;
        try {
            issueTypes = FeedbackIssueType.parseAndValidate(req.getIssueTypes());
        } catch (IllegalArgumentException e) {
            throw new ParamValidateException(e.getMessage());
        }

        LocalDateTime now = LocalDateTime.now();
        FingerprintResolution resolution = resolveFingerprint(req.getFingerprint(), now);
        if (resolution.duplicated() != null) {
            // 幂等窗口内重复提交：直接回执，不重复落库
            log.info("[Feedback] 重复提交命中幂等键 fingerprint={}, 返回原记录 id={}",
                    resolution.fingerprint(), resolution.duplicated().getId());
            return new FeedbackSubmitVO(resolution.duplicated().getId(), true,
                    resolution.duplicated().getCreateTime());
        }

        String ip = truncate(clientIp, 64);

        String fingerprint = resolution.fingerprint();
        Feedback entity = new Feedback();
        entity.setRating(level.getScore());
        entity.setRatingLabel(level.getLabel());
        entity.setContent(truncate(req.getContent(), MAX_CONTENT));
        entity.setIssueTypes(issueTypes.isEmpty() ? null : String.join(",", issueTypes));
        entity.setContact(truncate(req.getContact(), MAX_CONTACT));
        entity.setClientVersion(truncate(req.getClientVersion(), MAX_CLIENT_VERSION));
        entity.setSource(FeedbackSource.fromCode(req.getSource()).name());
        entity.setEnvInfo(truncate(req.getEnvInfo(), MAX_ENV_INFO));
        entity.setIp(ip);
        entity.setStatus("PENDING");
        entity.setFingerprint(fingerprint);
        entity.setUserId(truncate(req.getUserId(), 64));
        entity.setUserName(truncate(req.getUserName(), 128));
        entity.setDepartment(truncate(req.getDepartment(), 128));
        entity.setTenantId(truncate(req.getTenantId(), 64));
        entity.setCreateBy(currentOperator());
        entity.setUpdateBy(currentOperator());

        try {
            feedbackMapper.insertFeedback(entity);
        } catch (DuplicateKeyException e) {
            // 集群并发写入同一 fingerprint：回查原记录，保证幂等
            Feedback duplicated = feedbackMapper.selectByFingerprint(fingerprint);
            if (duplicated != null) {
                log.info("[Feedback] 命中并发重复提交 fingerprint={}, 返回原记录 id={}", fingerprint, duplicated.getId());
                return new FeedbackSubmitVO(duplicated.getId(), true, duplicated.getCreateTime());
            }
            throw e;
        }

        log.info("[Feedback] 收到反馈 id={}, rating={}, source={}, ip={}", entity.getId(), level.getScore(),
                entity.getSource(), ip);
        return new FeedbackSubmitVO(entity.getId(), false, now);
    }

    /** 反馈列表（管理端分页查询）。 */
    public PageResult<FeedbackVO> list(FeedbackQueryCondition cond) {
        cond.validate();
        LocalDateTime start = parseTime(cond.getStartTime(), "startTime");
        LocalDateTime end = parseTime(cond.getEndTime(), "endTime");

        int offset = (cond.page() - 1) * cond.size();
        List<Feedback> list = feedbackMapper.selectFeedbackPage(cond, start, end, offset, cond.size());
        long total = feedbackMapper.countFeedback(cond, start, end);

        List<FeedbackVO> vos = list.stream().map(this::toVO).collect(Collectors.toList());
        return new PageResult<>(vos, total, cond.page(), cond.size());
    }

    /**
     * 反馈详情（内部调用，不做归属校验：状态流转等管理操作由调用方保证权限）。
     *
     * @param id 反馈 ID
     * @return 详情
     */
    public FeedbackVO detail(Long id) {
        return toVO(requireExists(id));
    }

    /**
     * 反馈详情（带数据隔离）。
     *
     * @param id        反馈 ID
     * @param viewerSub 查看者的 OIDC sub；null 表示管理员（看全部），否则只能看自己提交的记录
     * @return 详情
     */
    public FeedbackVO detail(Long id, String viewerSub) {
        Feedback entity = requireExists(id);
        if (viewerSub != null && !viewerSub.equals(entity.getUserId())) {
            // 用「反馈不存在」而非「无权限」，避免遍历 id 探测他人反馈是否存在
            throw new BizException(ErrorCode.FEEDBACK_NOT_FOUND, "反馈不存在: id=" + id);
        }
        return toVO(entity);
    }

    /**
     * 统计概览（统计范围与列表筛选条件一致，筛选后概览随之变化）。
     *
     * @param cond 查询条件（分页参数不参与统计）
     * @return 概览数据
     */
    public FeedbackSummaryVO summary(FeedbackQueryCondition cond) {
        LocalDateTime start = parseTime(cond.getStartTime(), "startTime");
        LocalDateTime end = parseTime(cond.getEndTime(), "endTime");
        FeedbackSummaryVO vo = feedbackMapper.summaryFeedback(cond, start, end);
        return vo == null ? new FeedbackSummaryVO() : vo;
    }

    /**
     * 处理状态流转（PENDING → PROCESSING → DONE，允许任意状态间调整）。
     *
     * @param id     反馈 ID
     * @param status 目标状态
     * @return 更新后的详情
     */
    @Transactional(rollbackFor = Exception.class)
    public FeedbackVO updateStatus(Long id, String status) {
        FeedbackStatus target = FeedbackStatus.fromCode(status);
        if (target == null) {
            throw new ParamValidateException("未知的处理状态: " + status);
        }
        Feedback existing = requireExists(id);
        if (!target.name().equals(existing.getStatus())) {
            feedbackMapper.updateFeedbackStatus(id, target.name(), currentOperator());
            log.info("[Feedback] 状态流转 id={}, {} -> {}, operator={}",
                    id, existing.getStatus(), target.name(), currentOperator());
        }
        return detail(id);
    }

    /** 校验反馈存在。 */
    private Feedback requireExists(Long id) {
        Feedback entity = id == null ? null : feedbackMapper.selectFeedbackById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.FEEDBACK_NOT_FOUND, "反馈不存在: id=" + id);
        }
        return entity;
    }

    /**
     * 幂等键解析结果。
     *
     * @param fingerprint 最终使用的幂等键
     * @param duplicated  命中的重复记录（非 null 表示应直接回执，不再落库）
     */
    private record FingerprintResolution(String fingerprint, Feedback duplicated) {}

    /**
     * 幂等键解析：命中窗口内记录返回原记录；超窗口（如用户隔天打开旧页面再提交）生成新键，
     * 避免与历史记录撞唯一索引。
     */
    private FingerprintResolution resolveFingerprint(String raw, LocalDateTime now) {
        if (raw == null || raw.isBlank()) {
            return new FingerprintResolution(UUID.randomUUID().toString(), null);
        }
        String fingerprint = raw.trim();
        Feedback existing = feedbackMapper.selectByFingerprint(fingerprint);
        if (existing == null) {
            return new FingerprintResolution(fingerprint, null);
        }
        boolean withinWindow = existing.getCreateTime() != null
                && existing.getCreateTime().isAfter(now.minusMinutes(feedbackProperties.getIdempotentWindowMinutes()));
        if (withinWindow) {
            return new FingerprintResolution(fingerprint, existing);
        }
        return new FingerprintResolution(UUID.randomUUID().toString(), null);
    }

    private LocalDateTime parseTime(String text, String field) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return LenientLocalDateTimeParser.parse(text);
        } catch (DateTimeParseException e) {
            throw new ParamValidateException(field + " 时间格式非法: " + text);
        }
    }

    private FeedbackVO toVO(Feedback entity) {
        FeedbackVO vo = new FeedbackVO();
        vo.setId(entity.getId());
        vo.setRating(entity.getRating());
        vo.setRatingLabel(entity.getRatingLabel() != null
                ? entity.getRatingLabel()
                : RatingLevel.labelOf(entity.getRating()));
        vo.setContent(entity.getContent());
        vo.setIssueTypes(splitTypes(entity.getIssueTypes()));
        vo.setIssueTypeLabels(FeedbackIssueType.toLabels(entity.getIssueTypes()));
        vo.setContact(entity.getContact());
        vo.setClientVersion(entity.getClientVersion());
        vo.setSource(entity.getSource());
        vo.setEnvInfo(entity.getEnvInfo());
        vo.setIp(entity.getIp());
        vo.setUserId(entity.getUserId());
        vo.setUserName(entity.getUserName());
        vo.setDepartment(entity.getDepartment());
        vo.setTenantId(entity.getTenantId());
        vo.setStatus(entity.getStatus());
        FeedbackStatus status = FeedbackStatus.fromCode(entity.getStatus());
        vo.setStatusLabel(status == null ? entity.getStatus() : status.getLabel());
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }

    private List<String> splitTypes(String csv) {
        if (csv == null || csv.isEmpty()) {
            return new ArrayList<>();
        }
        return Arrays.stream(csv.split(","))
                .filter(s -> !s.trim().isEmpty())
                .collect(Collectors.toList());
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    /** 当前操作人：OIDC access_token 中的真实用户名（非 HTTP 请求场景降级 system）。 */
    private String currentOperator() {
        return AuthContext.operator();
    }
}
