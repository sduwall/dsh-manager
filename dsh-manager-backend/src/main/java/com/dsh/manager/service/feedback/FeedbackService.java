package com.dsh.manager.service.feedback;

import com.dsh.manager.common.LenientLocalDateTimeParser;
import com.dsh.manager.config.FeedbackProperties;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.domain.dto.FeedbackQueryCondition;
import com.dsh.manager.domain.dto.FeedbackSubmitRequest;
import com.dsh.manager.domain.dto.FeedbackTimeRange;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.Feedback;
import com.dsh.manager.domain.entity.FeedbackAttachment;
import com.dsh.manager.domain.entity.FeedbackReply;
import com.dsh.manager.domain.enums.FeedbackIssueType;
import com.dsh.manager.domain.enums.FeedbackSenderType;
import com.dsh.manager.domain.enums.FeedbackSeverity;
import com.dsh.manager.domain.enums.FeedbackSource;
import com.dsh.manager.domain.enums.FeedbackStatus;
import com.dsh.manager.domain.enums.FeedbackType;
import com.dsh.manager.domain.enums.RatingLevel;
import com.dsh.manager.domain.vo.FeedbackAttachmentVO;
import com.dsh.manager.domain.vo.FeedbackReplyCountVO;
import com.dsh.manager.domain.vo.FeedbackReplyRowVO;
import com.dsh.manager.domain.vo.FeedbackReplyVO;
import com.dsh.manager.domain.vo.FeedbackSubmitVO;
import com.dsh.manager.domain.vo.FeedbackSummaryVO;
import com.dsh.manager.domain.vo.FeedbackTimelineMessageVO;
import com.dsh.manager.domain.vo.FeedbackUserReplyCountVO;
import com.dsh.manager.domain.vo.FeedbackUserVO;
import com.dsh.manager.domain.vo.FeedbackVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.FeedbackAttachmentMapper;
import com.dsh.manager.repository.FeedbackMapper;
import com.dsh.manager.repository.FeedbackReplyMapper;
import com.dsh.manager.service.notice.NoticeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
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
 *   <li><b>双向闭环</b>：管理员回复 / 用户追评写入对话流表，状态流转写 SYSTEM 轨迹；
 *       详情按时间正序返回完整聊天记录，列表用批量聚合带出回复数避免 N+1。</li>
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
    private static final int MAX_MODULE_PATH = 128;
    /** 单用户会话时间线最多带的反馈数，防止超大结果集拖垮页面 */
    private static final int TIMELINE_FEEDBACK_LIMIT = 200;

    private final FeedbackMapper feedbackMapper;
    private final FeedbackProperties feedbackProperties;
    private final FeedbackReplyMapper feedbackReplyMapper;
    private final FeedbackAttachmentMapper feedbackAttachmentMapper;
    private final NoticeService noticeService;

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
        // 反馈类型 / 严重程度：非法 code 一律按未选处理（选填字段，不因枚举外值拒绝提交）
        FeedbackType feedbackType = FeedbackType.fromCode(req.getFeedbackType());
        entity.setFeedbackType(feedbackType == null ? null : feedbackType.name());
        FeedbackSeverity severity = FeedbackSeverity.fromCode(req.getSeverity());
        entity.setSeverity(severity == null ? null : severity.name());
        entity.setModulePath(truncate(req.getModulePath(), MAX_MODULE_PATH));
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

    /** 反馈列表（管理端分页查询），批量带出回复数。 */
    public PageResult<FeedbackVO> list(FeedbackQueryCondition cond) {
        normalizeQuery(cond);
        FeedbackTimeRange times = parseTimes(cond);

        int offset = (cond.page() - 1) * cond.size();
        List<Feedback> list = feedbackMapper.selectFeedbackPage(cond, times, offset, cond.size());
        long total = feedbackMapper.countFeedback(cond, times);

        Map<Long, FeedbackReplyCountVO> counts = batchReplyCounts(list);

        List<FeedbackVO> vos = list.stream().map(e -> {
            FeedbackVO vo = toVO(e);
            FeedbackReplyCountVO c = counts.get(e.getId());
            vo.setReplyCount(c == null ? 0 : c.getCnt() == null ? 0 : c.getCnt());
            return vo;
        }).collect(Collectors.toList());
        return new PageResult<>(vos, total, cond.page(), cond.size());
    }

    /** 反馈列表的回复数批量聚合（一次查询，空列表直接返回空 Map）。 */
    private Map<Long, FeedbackReplyCountVO> batchReplyCounts(List<Feedback> list) {
        if (list.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> ids = list.stream().map(Feedback::getId).collect(Collectors.toList());
        return feedbackReplyMapper.countByFeedbackIds(ids);
    }

    /**
     * 反馈详情（内部调用，不做归属校验：状态流转等管理操作由调用方保证权限）。
     *
     * @param id 反馈 ID
     * @return 详情
     */
    public FeedbackVO detail(Long id) {
        return detailWithReplies(requireExists(id), null);
    }

    /**
     * 反馈详情（带数据隔离 + 对话流）。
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
        return detailWithReplies(entity, viewerSub);
    }

    /** 组装详情：主表 VO + 对话流 + 截图附件。 */
    private FeedbackVO detailWithReplies(Feedback entity, String viewerSub) {
        FeedbackVO vo = toVO(entity);
        List<FeedbackReplyVO> replies = feedbackReplyMapper.selectByFeedbackId(entity.getId())
                .stream().map(r -> toReplyVO(r, viewerSub)).collect(Collectors.toList());
        vo.setReplies(replies);
        vo.setReplyCount(replies.size());
        // 附件按反馈批量取（此处单条即一次查询），仅回传元信息与下载 URL
        List<FeedbackAttachmentVO> attachments = feedbackAttachmentMapper.selectByFeedbackId(entity.getId())
                .stream().map(this::toAttachmentVO).collect(Collectors.toList());
        vo.setAttachments(attachments);
        return vo;
    }

    private FeedbackAttachmentVO toAttachmentVO(FeedbackAttachment entity) {
        FeedbackAttachmentVO vo = new FeedbackAttachmentVO();
        vo.setId(entity.getId());
        vo.setFeedbackId(entity.getFeedbackId());
        vo.setFileName(entity.getFileName());
        vo.setContentType(entity.getContentType());
        vo.setFileSize(entity.getFileSize());
        vo.setUrl(FeedbackApiPaths.attachmentUrl(entity.getId()));
        vo.setCreateTime(entity.getCreateTime());
        return vo;
    }

    /**
     * 统计概览（统计范围与列表筛选条件一致，筛选后概览随之变化）。
     */
    public FeedbackSummaryVO summary(FeedbackQueryCondition cond) {
        normalizeQuery(cond);
        FeedbackSummaryVO vo = feedbackMapper.summaryFeedback(cond, parseTimes(cond));
        return vo == null ? new FeedbackSummaryVO() : vo;
    }

    /**
     * 回复流水（管控端「反馈会话 - 回复流水」tab）：一条对话消息一行，带所属反馈摘要。
     *
     * <p>共用反馈列表的筛选条件与隔离口径（管理员看全部、普通用户看自己），
     * 额外支持按消息类型 / 回复人 / 回复关键词筛选。
     */
    public PageResult<FeedbackReplyRowVO> replyFlow(FeedbackQueryCondition cond) {
        normalizeQuery(cond);
        // 回复流水与反馈列表共用隔离条件：非管理员强制 ownerSub，避免看到他人对话
        FeedbackTimeRange times = parseTimes(cond);
        int offset = (cond.page() - 1) * cond.size();
        List<FeedbackReplyRowVO> rows = feedbackReplyMapper.selectReplyFlow(cond, times, offset, cond.size());
        long total = feedbackReplyMapper.countReplyFlow(cond, times);
        rows.forEach(r -> r.setStatusLabel(statusLabel(r.getStatus())));
        return new PageResult<>(rows, total, cond.page(), cond.size());
    }

    /**
     * 用户聚合列表（管控端「反馈会话 - 用户会话」tab 左侧）：按 user_id 分组。
     *
     * <p>回复数与最近互动时间通过 {@code countRepliesByUserIds} 一次批量补齐，
     * 避免逐用户查询造成 N+1。
     */
    public PageResult<FeedbackUserVO> listUsers(FeedbackQueryCondition cond) {
        normalizeQuery(cond);
        FeedbackTimeRange times = parseTimes(cond);
        int offset = (cond.page() - 1) * cond.size();
        List<FeedbackUserVO> users = feedbackMapper.selectFeedbackUsers(cond, times, offset, cond.size());
        long total = feedbackMapper.countFeedbackUsers(cond, times);

        if (!users.isEmpty()) {
            List<String> ids = users.stream().map(FeedbackUserVO::getUserId)
                    .filter(id -> id != null && !id.isBlank()).distinct().collect(Collectors.toList());
            if (!ids.isEmpty()) {
                Map<String, FeedbackUserReplyCountVO> counts = feedbackReplyMapper.countRepliesByUserIds(ids);
                users.forEach(u -> {
                    FeedbackUserReplyCountVO c = counts.get(u.getUserId());
                    u.setReplyCount(c == null || c.getCnt() == null ? 0 : c.getCnt());
                    // 最近互动 = 反馈最近提交/更新 与 最近回复 的较大值
                    LocalDateTime replyLast = c == null ? null : c.getLastTime();
                    if (replyLast != null && (u.getLastTime() == null || replyLast.isAfter(u.getLastTime()))) {
                        u.setLastTime(replyLast);
                    }
                });
            }
        }
        return new PageResult<>(users, total, cond.page(), cond.size());
    }

    /**
     * 单用户会话时间线（管控端「用户会话」tab 右侧）：跨该用户全部反馈合并成一条聊天记录。
     *
     * <p>反馈原始正文作为 FEEDBACK 消息，对话流作为 REPLY 消息，按时间正序合并；
     * 两次查询（反馈 + 批量回复）避免 N+1。带 {@link #TIMELINE_FEEDBACK_LIMIT} 上限。
     */
    public List<FeedbackTimelineMessageVO> userTimeline(String userId) {
        if (userId == null || userId.isBlank()) {
            return Collections.emptyList();
        }
        List<Feedback> feedbacks = feedbackMapper.selectFeedbackByUser(userId.trim(), TIMELINE_FEEDBACK_LIMIT);
        if (feedbacks.isEmpty()) {
            return Collections.emptyList();
        }

        List<Long> ids = feedbacks.stream().map(Feedback::getId).collect(Collectors.toList());
        // 一次批量取附件，按 feedbackId 分组，避免逐条反馈查询
        Map<Long, List<FeedbackAttachmentVO>> attachmentsByFeedback = feedbackAttachmentMapper.selectByFeedbackIds(ids)
                .stream().map(this::toAttachmentVO)
                .collect(Collectors.groupingBy(FeedbackAttachmentVO::getFeedbackId));

        List<FeedbackTimelineMessageVO> messages = new ArrayList<>();
        for (Feedback f : feedbacks) {
            FeedbackTimelineMessageVO first = new FeedbackTimelineMessageVO();
            first.setKind("FEEDBACK");
            first.setId(f.getId());
            first.setFeedbackId(f.getId());
            first.setSenderType("USER");
            first.setSenderName(f.getUserName() != null ? f.getUserName() : "用户");
            first.setContent(f.getContent());
            first.setCreateTime(f.getCreateTime());
            first.setRating(f.getRating());
            first.setStatus(f.getStatus());
            first.setStatusLabel(statusLabel(f.getStatus()));
            first.setSource(f.getSource());
            first.setFeedbackTypeLabel(FeedbackType.labelOf(f.getFeedbackType()));
            first.setSeverityLabel(FeedbackSeverity.labelOf(f.getSeverity()));
            first.setModulePath(f.getModulePath());
            first.setAttachments(attachmentsByFeedback.getOrDefault(f.getId(), Collections.emptyList()));
            messages.add(first);
        }

        List<FeedbackReply> replies = feedbackReplyMapper.selectByFeedbackIds(ids);
        Map<Long, Feedback> feedbackById = feedbacks.stream()
                .collect(Collectors.toMap(Feedback::getId, e -> e, (a, b) -> a));
        for (FeedbackReply r : replies) {
            FeedbackTimelineMessageVO msg = new FeedbackTimelineMessageVO();
            msg.setKind("REPLY");
            msg.setId(r.getId());
            msg.setFeedbackId(r.getFeedbackId());
            msg.setSenderType(r.getSenderType());
            msg.setSenderName(r.getSenderName());
            msg.setContent(r.getContent());
            msg.setCreateTime(r.getCreateTime());
            Feedback parent = feedbackById.get(r.getFeedbackId());
            if (parent != null) {
                msg.setRating(parent.getRating());
                msg.setStatus(parent.getStatus());
                msg.setStatusLabel(statusLabel(parent.getStatus()));
                msg.setSource(parent.getSource());
            }
            messages.add(msg);
        }

        // 时间正序 + id 兜底，保证同一秒内消息顺序稳定
        messages.sort((a, b) -> {
            int c = a.getCreateTime() == null ? (b.getCreateTime() == null ? 0 : -1)
                    : (b.getCreateTime() == null ? 1 : a.getCreateTime().compareTo(b.getCreateTime()));
            return c != 0 ? c : Long.compare(a.getId(), b.getId());
        });
        return messages;
    }

    private String statusLabel(String status) {
        FeedbackStatus s = FeedbackStatus.fromCode(status);
        return s == null ? status : s.getLabel();
    }

    /**
     * 查询条件规范化：校验分页 + LIKE 通配符转义（防止用户输入 %/_ 扫描全表）。
     * 转义字符由 SQL 的 LIKE 默认反斜杠处理，这里只替换字面量。
     */
    private void normalizeQuery(FeedbackQueryCondition cond) {
        cond.validate();
        cond.setKeyword(escapeLike(cond.getKeyword()));
        cond.setUserName(escapeLike(cond.getUserName()));
        cond.setDepartment(escapeLike(cond.getDepartment()));
        cond.setIp(escapeLike(cond.getIp()));
        cond.setModulePath(escapeLike(cond.getModulePath()));
        cond.setReplyKeyword(escapeLike(cond.getReplyKeyword()));
    }

    private String escapeLike(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /** 解析全部时间范围为服务端对象；非法时间抛 40001。 */
    private FeedbackTimeRange parseTimes(FeedbackQueryCondition cond) {
        return new FeedbackTimeRange(
                parseTime(cond.getStartTime(), "startTime"),
                parseTime(cond.getEndTime(), "endTime"),
                parseTime(cond.getUpdateStartTime(), "updateStartTime"),
                parseTime(cond.getUpdateEndTime(), "updateEndTime"),
                parseTime(cond.getReplyStartTime(), "replyStartTime"),
                parseTime(cond.getReplyEndTime(), "replyEndTime"));
    }

    /**
     * 处理状态流转（有限状态机 + SYSTEM 轨迹）。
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
        FeedbackStatus current = FeedbackStatus.fromCode(existing.getStatus());
        if (!target.name().equals(existing.getStatus())) {
            if (current == null || !current.canTransitionTo(target)) {
                throw new ParamValidateException(
                        "不允许从「" + (current == null ? existing.getStatus() : current.getLabel())
                                + "」流转到「" + target.getLabel() + "」；允许的下一步："
                                + (current == null ? "待处理/处理中/已处理" : current.targetLabels()));
            }
            feedbackMapper.updateFeedbackStatus(id, target.name(), currentOperator());
            appendSystemReply(id, "将状态从「" + (current == null ? existing.getStatus() : current.getLabel())
                    + "」变更为「" + target.getLabel() + "」");
            log.info("[Feedback] 状态流转 id={}, {} -> {}, operator={}",
                    id, existing.getStatus(), target.name(), currentOperator());
        }
        return detail(id);
    }

    /**
     * 管理员回复：写 ADMIN 消息；若当前为 PENDING 则自动接单转 PROCESSING 并留轨迹。
     *
     * @param id        反馈 ID
     * @param content   回复内容
     * @param senderId  管理员 OIDC sub
     * @param senderName 管理员展示名
     * @return 新增的回复消息
     */
    @Transactional(rollbackFor = Exception.class)
    public FeedbackReplyVO replyByAdmin(Long id, String content, String senderId, String senderName) {
        Feedback existing = requireExists(id);
        String text = truncate(content, MAX_CONTENT);
        if (text == null || text.isEmpty()) {
            throw new ParamValidateException("回复内容不能为空");
        }
        FeedbackStatus current = FeedbackStatus.fromCode(existing.getStatus());
        if (current == FeedbackStatus.PENDING) {
            // 管理员回复即视为接单，避免用户看到「已回复但状态还是待处理」
            feedbackMapper.updateFeedbackStatus(id, FeedbackStatus.PROCESSING.name(), currentOperator());
            appendSystemReply(id, "管理员回复时自动接单：待处理 → 处理中");
        }
        FeedbackReply saved = insertReply(id, FeedbackSenderType.ADMIN, senderId, senderName, text);
        log.info("[Feedback] 管理员回复 id={}, replyId={}, operator={}", id, saved.getId(), senderName);
        // 通知反馈提交人：他只在客户端/管控端里等，没有站内信就只能靠反复刷页面。
        if (existing.getUserId() != null && !existing.getUserId().isBlank()) {
            noticeService.notifyUser(existing.getUserId(), "你的反馈收到管理员回复",
                    truncate(text, 200), "FEEDBACK", "INFO", "/feedback/detail/" + id);
        }
        return toReplyVO(saved, senderId);
    }

    /**
     * 用户追评：写 USER 消息；若当前为 DONE 则自动重开转 PROCESSING 并留轨迹。
     *
     * @param id        反馈 ID
     * @param content   追评内容
     * @param viewerSub 当前用户 OIDC sub（归属校验）
     * @param senderName 用户展示名
     * @return 新增的追评消息
     */
    @Transactional(rollbackFor = Exception.class)
    public FeedbackReplyVO replyByUser(Long id, String content, String viewerSub, String senderName) {
        Feedback existing = requireExists(id);
        if (viewerSub == null || !viewerSub.equals(existing.getUserId())) {
            throw new BizException(ErrorCode.FEEDBACK_NOT_FOUND, "反馈不存在: id=" + id);
        }
        String text = truncate(content, MAX_CONTENT);
        if (text == null || text.isEmpty()) {
            throw new ParamValidateException("追评内容不能为空");
        }
        FeedbackStatus current = FeedbackStatus.fromCode(existing.getStatus());
        if (current == FeedbackStatus.DONE) {
            // 用户追加新信息即重开工单，避免「已处理」却还在对话
            feedbackMapper.updateFeedbackStatus(id, FeedbackStatus.PROCESSING.name(), currentOperator());
            appendSystemReply(id, "用户追评后自动重开：已处理 → 处理中");
        }
        FeedbackReply saved = insertReply(id, FeedbackSenderType.USER, viewerSub, senderName, text);
        log.info("[Feedback] 用户追评 id={}, replyId={}, user={}", id, saved.getId(), viewerSub);
        return toReplyVO(saved, viewerSub);
    }

    /** 写入一条消息并返回（回填主键）。 */
    private FeedbackReply insertReply(Long feedbackId, FeedbackSenderType type,
                                      String senderId, String senderName, String content) {
        FeedbackReply entity = new FeedbackReply();
        entity.setFeedbackId(feedbackId);
        entity.setSenderType(type.name());
        entity.setSenderId(truncate(senderId, 64));
        entity.setSenderName(truncate(senderName, 128));
        entity.setContent(content);
        feedbackReplyMapper.insertReply(entity);
        return entity;
    }

    /** 写入系统轨迹消息（状态流转可见）。 */
    private void appendSystemReply(Long feedbackId, String text) {
        insertReply(feedbackId, FeedbackSenderType.SYSTEM, currentOperator(), currentOperator(), text);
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
        vo.setFeedbackType(entity.getFeedbackType());
        vo.setFeedbackTypeLabel(FeedbackType.labelOf(entity.getFeedbackType()));
        vo.setSeverity(entity.getSeverity());
        vo.setSeverityLabel(FeedbackSeverity.labelOf(entity.getSeverity()));
        vo.setModulePath(entity.getModulePath());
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

    private FeedbackReplyVO toReplyVO(FeedbackReply entity, String viewerSub) {
        FeedbackReplyVO vo = new FeedbackReplyVO();
        vo.setId(entity.getId());
        vo.setFeedbackId(entity.getFeedbackId());
        vo.setSenderType(entity.getSenderType());
        vo.setSenderName(entity.getSenderName());
        vo.setContent(entity.getContent());
        vo.setCreateTime(entity.getCreateTime());
        // 管理员视角 viewerSub=null：其看到的 ADMIN/SYSTEM 消息也标为 mine 不合适，
        // 统一 false；管控端靠 senderType 区分左右。客户端用户视角按 sub 精确标记自己的追评。
        vo.setMine(viewerSub != null && viewerSub.equals(entity.getSenderId()));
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
