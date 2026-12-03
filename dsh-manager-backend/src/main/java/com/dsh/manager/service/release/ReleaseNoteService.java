package com.dsh.manager.service.release;

import com.dsh.manager.common.MarkdownRenderUtil;
import com.dsh.manager.common.LenientLocalDateTimeParser;
import com.dsh.manager.common.VersionCompareUtil;
import com.dsh.manager.config.ReleaseProperties;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.domain.dto.ReleaseQueryCondition;
import com.dsh.manager.domain.dto.ReleaseSaveRequest;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.ReleaseNote;
import com.dsh.manager.domain.enums.ReleaseStatus;
import com.dsh.manager.domain.vo.ReleaseNoteVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.ReleaseNoteMapper;
import com.dsh.manager.service.cache.ReleaseLatestCache;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.dsh.manager.service.notice.NoticeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 【设置 - 版本情况】版本发布说明服务。
 *
 * <p>关键设计（集群多实例）：
 * <ul>
 *   <li><b>latest 不落库</b>：每次查询按「版本号 semver 倒序 → 发布时间倒序」计算，
 *       避免多实例并发发布时写标记产生"两个最新/没有最新"的中间态。</li>
 *   <li><b>排序在内存进行</b>：版本数量有限（上限 {@code dsh.release.max-list-size}），
 *       内存排序保证"列表排序"与"最新版本判定"规则完全一致，各实例结果一致。</li>
 *   <li><b>缓存只加速、可降级</b>：最新版本缓存走 Redis（可选），写操作后主动 evict，
 *       Redis 不可用时全部回退 DB。</li>
 *   <li><b>发布幂等</b>：version 唯一索引为最终仲裁，重复发布返回 40901。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReleaseNoteService {

    /** 版本排序：版本号 semver 倒序 → 发布时间倒序 → ID 倒序。 */
    private static final Comparator<ReleaseNote> VERSION_DESC =
            Comparator.<ReleaseNote, String>comparing(ReleaseNote::getVersion,
                            (a, b) -> VersionCompareUtil.compare(b, a))
                    .thenComparing(ReleaseNote::getPublishTime,
                            Comparator.nullsLast(Comparator.<LocalDateTime>reverseOrder()))
                    .thenComparing(ReleaseNote::getId, Comparator.<Long>reverseOrder());

    private final ReleaseNoteMapper releaseNoteMapper;
    private final ReleaseProperties releaseProperties;
    private final ReleaseLatestCache latestCache;
    private final NoticeService noticeService;

    /**
     * 版本列表（默认仅已发布版本；管理端可传 {@code includeDraft=true}）。
     *
     * @param cond 查询条件
     * @return 分页结果（按版本倒序）
     */
    public PageResult<ReleaseNoteVO> list(ReleaseQueryCondition cond) {
        cond.validate();
        LocalDateTime start = parseTime(cond.getStartTime(), "startTime");
        LocalDateTime end = parseTime(cond.getEndTime(), "endTime");
        List<ReleaseNote> all = new ArrayList<>(
                releaseNoteMapper.selectForList(cond, start, end, releaseProperties.getMaxListSize()));
        all.sort(VERSION_DESC);

        Long latestId = resolveLatestId();
        LocalDateTime now = LocalDateTime.now();
        int page = cond.page();
        int size = cond.size();
        int from = Math.min((page - 1) * size, all.size());
        int to = Math.min(from + size, all.size());

        List<ReleaseNoteVO> vos = all.subList(from, to).stream()
                .map(e -> toVO(e, latestId, now))
                .collect(Collectors.toList());
        return new PageResult<>(vos, all.size(), page, size);
    }

    /**
     * 最新版本（前端红点检测用，走缓存）。
     *
     * @return 最新版本；无已发布版本时返回 null
     */
    public ReleaseNoteVO latest() {
        ReleaseNoteVO cached = latestCache.get();
        if (cached != null) {
            return cached;
        }
        List<ReleaseNote> published = loadPublished();
        if (published.isEmpty()) {
            return null;
        }
        ReleaseNote top = published.get(0);
        ReleaseNoteVO vo = toVO(top, top.getId(), LocalDateTime.now());
        latestCache.put(vo);
        return vo;
    }

    /** 版本详情。 */
    public ReleaseNoteVO detail(Long id) {
        return toVO(requireEnabled(id), resolveLatestId(), LocalDateTime.now());
    }

    /** 新增版本（草稿或立即发布）。 */
    @Transactional(rollbackFor = Exception.class)
    public ReleaseNoteVO create(ReleaseSaveRequest req) {
        String version = normalizeVersion(req.getVersion());
        ensureVersionUnique(version, null);

        boolean publishNow = Boolean.TRUE.equals(req.getPublishNow());
        LocalDateTime now = LocalDateTime.now();

        ReleaseNote entity = new ReleaseNote();
        entity.setVersion(version);
        entity.setTitle(trimToNull(req.getTitle()));
        entity.setReleaseDate(parseReleaseDate(req.getReleaseDate(), publishNow ? now.toLocalDate() : null));
        entity.setContentMd(req.getContentMd());
        entity.setStatus(publishNow ? ReleaseStatus.PUBLISHED.name() : ReleaseStatus.DRAFT.name());
        entity.setPublishTime(publishNow ? now : null);
        entity.setCreateBy(currentOperator());
        entity.setUpdateBy(currentOperator());
        releaseNoteMapper.insertRelease(entity);

        latestCache.evict();
        log.info("[Release] 新增版本 id={}, version={}, status={}, operator={}",
                entity.getId(), version, entity.getStatus(), currentOperator());
        if (publishNow) {
            publishNotice(version, entity.getTitle());
        }
        return detail(entity.getId());
    }

    /** 编辑版本（已发布版本编辑后保持发布态，不改写 publish_time）。 */
    @Transactional(rollbackFor = Exception.class)
    public ReleaseNoteVO update(Long id, ReleaseSaveRequest req) {
        ReleaseNote existing = requireEnabled(id);
        String version = normalizeVersion(req.getVersion());
        ensureVersionUnique(version, id);

        ReleaseNote entity = new ReleaseNote();
        entity.setId(id);
        entity.setVersion(version);
        entity.setTitle(trimToNull(req.getTitle()));
        entity.setReleaseDate(parseReleaseDate(req.getReleaseDate(), existing.getReleaseDate()));
        entity.setContentMd(req.getContentMd());
        entity.setUpdateBy(currentOperator());
        if (releaseNoteMapper.updateRelease(entity) == 0) {
            throw new BizException(ErrorCode.RELEASE_NOT_FOUND, "版本不存在或已删除: id=" + id);
        }

        // 传 publishNow=true 且当前非发布态 → 立即发布（写 publish_time）
        if (Boolean.TRUE.equals(req.getPublishNow()) && !ReleaseStatus.PUBLISHED.name().equals(existing.getStatus())) {
            releaseNoteMapper.updateStatus(id, ReleaseStatus.PUBLISHED.name(), currentOperator());
            publishNotice(version, entity.getTitle());
        }

        latestCache.evict();
        log.info("[Release] 编辑版本 id={}, version={}", id, version);
        return detail(id);
    }

    /** 发布版本（幂等：已发布直接返回）。 */
    @Transactional(rollbackFor = Exception.class)
    public ReleaseNoteVO publish(Long id) {
        ReleaseNote existing = requireEnabled(id);
        if (!ReleaseStatus.PUBLISHED.name().equals(existing.getStatus())) {
            releaseNoteMapper.updateStatus(id, ReleaseStatus.PUBLISHED.name(), currentOperator());
            log.info("[Release] 发布版本 id={}, version={}", id, existing.getVersion());
            publishNotice(existing.getVersion(), existing.getTitle());
        }
        latestCache.evict();
        return detail(id);
    }

    /**
     * 发版公告：版本首次对外发布时广播一条通知。
     *
     * <p>只广播「首次发布」，下线/重新上线不重复打扰；通知失败不影响发版主流程
     * （{@link NoticeService} 内部吞异常只记日志）。
     */
    private void publishNotice(String version, String title) {
        String head = "新版本 " + version + " 已发布";
        String content = (title == null || title.isBlank()) ? head : head + "：" + title;
        noticeService.broadcast(head, content, "RELEASE", "SUCCESS", "/releases");
    }

    /** 下线版本（保留 publish_time 便于追溯与重新发布）。 */
    @Transactional(rollbackFor = Exception.class)
    public ReleaseNoteVO offline(Long id) {
        ReleaseNote existing = requireEnabled(id);
        releaseNoteMapper.updateStatus(id, ReleaseStatus.OFFLINE.name(), currentOperator());
        latestCache.evict();
        log.info("[Release] 下线版本 id={}, version={}", id, existing.getVersion());
        return detail(id);
    }

    /** 逻辑删除版本。 */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        if (releaseNoteMapper.logicDeleteById(id, currentOperator()) == 0) {
            throw new BizException(ErrorCode.RELEASE_NOT_FOUND, "版本不存在或已删除: id=" + id);
        }
        latestCache.evict();
        log.info("[Release] 删除版本 id={}", id);
    }

    /** 校验记录存在且未删除。 */
    private ReleaseNote requireEnabled(Long id) {
        ReleaseNote entity = releaseNoteMapper.selectEnabledById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.RELEASE_NOT_FOUND, "版本不存在或已删除: id=" + id);
        }
        return entity;
    }

    /** 版本号唯一校验（集群并发由 DB 唯一索引兜底）。 */
    private void ensureVersionUnique(String version, Long excludeId) {
        if (releaseNoteMapper.countByVersion(version, excludeId) > 0) {
            throw new BizException(ErrorCode.VERSION_ALREADY_EXISTS, "版本号已存在: " + version);
        }
    }

    /** 版本号归一化（仅去空格；非空由 DTO {@code @NotBlank} 保证，不再做格式校验）。 */
    private String normalizeVersion(String raw) {
        return raw == null ? "" : raw.trim();
    }

    /** 加载全部已发布版本（按版本倒序，缓存/最新判定共用）。 */
    private List<ReleaseNote> loadPublished() {
        ReleaseQueryCondition cond = new ReleaseQueryCondition();
        cond.setIncludeDraft(false);
        List<ReleaseNote> published = new ArrayList<>(
                releaseNoteMapper.selectForList(cond, null, null, releaseProperties.getMaxListSize()));
        published.sort(VERSION_DESC);
        return published;
    }

    /** 最新版本 ID（缓存优先，未命中回查 DB）。 */
    private Long resolveLatestId() {
        ReleaseNoteVO cached = latestCache.get();
        if (cached != null) {
            return cached.getId();
        }
        List<ReleaseNote> published = loadPublished();
        return published.isEmpty() ? null : published.get(0).getId();
    }

    /** 实体 → VO（含分节解析、安全 HTML、最新/NEW 标记）。 */
    private ReleaseNoteVO toVO(ReleaseNote entity, Long latestId, LocalDateTime now) {
        ReleaseNoteVO vo = new ReleaseNoteVO();
        vo.setId(entity.getId());
        vo.setVersion(entity.getVersion());
        vo.setTitle(entity.getTitle());
        vo.setReleaseDate(entity.getReleaseDate());
        vo.setPublishTime(entity.getPublishTime());
        vo.setStatus(entity.getStatus());
        ReleaseStatus status = ReleaseStatus.fromCode(entity.getStatus());
        vo.setStatusLabel(status == null ? entity.getStatus() : status.getLabel());

        boolean published = ReleaseStatus.PUBLISHED.name().equals(entity.getStatus());
        vo.setLatest(published && latestId != null && latestId.equals(entity.getId()));
        vo.setNewFlag(entity.getPublishTime() != null
                && entity.getPublishTime().isAfter(now.minusDays(releaseProperties.getNewFlagDays())));

        String md = entity.getContentMd();
        vo.setContentMd(md);
        vo.setSections(MarkdownRenderUtil.parseSections(md));
        vo.setContentHtml(MarkdownRenderUtil.toSafeHtml(md));

        vo.setCreateBy(entity.getCreateBy());
        vo.setUpdateBy(entity.getUpdateBy());
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }

    /** 发布时间范围解析（宽松格式：yyyy-MM-dd HH:mm:ss 或 yyyy-MM-dd）。 */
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

    private LocalDate parseReleaseDate(String text, LocalDate fallback) {
        if (text == null || text.isBlank()) {
            return fallback;
        }
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new ParamValidateException("发布日期格式应为 yyyy-MM-dd: " + text);
        }
    }

    private static String trimToNull(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** 当前操作人：OIDC access_token 中的真实用户名（非 HTTP 请求场景降级 system）。 */
    private String currentOperator() {
        return AuthContext.operator();
    }
}
