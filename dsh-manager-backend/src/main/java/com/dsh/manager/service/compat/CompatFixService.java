package com.dsh.manager.service.compat;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.common.DshVersionRange;
import com.dsh.manager.domain.dto.CompatFixProposal;
import com.dsh.manager.domain.dto.CompatFixReviewRequest;
import com.dsh.manager.domain.dto.CompatFixSubmitRequest;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.CompatFixEvent;
import com.dsh.manager.domain.entity.CompatFixReporter;
import com.dsh.manager.domain.entity.CompatFixRequest;
import com.dsh.manager.domain.vo.CompatFixVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.CompatFixEventMapper;
import com.dsh.manager.repository.CompatFixReporterMapper;
import com.dsh.manager.repository.CompatFixRequestMapper;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.notice.NoticeService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 版本修正工单：客户端上报 → 管理员审核 → 生效，三权分离的闭环。
 *
 * <p>为什么不让客户端直接改：一台机器的 dsh 运行时版本只是<b>它自己</b>的现状，
 * 公共的配方/工作台目录是所有客户端共用的。放任客户端回写，等于让任意终端改公共配置；
 * 所以这里只让客户端「提出建议」，写入必须过管理员审批（{@code compat:fix:review}）。
 *
 * <p>状态机见 {@link CompatFixStatus}；每次流转写 {@code tbl_compat_fix_event}，
 * 工单本身按 {@code fingerprint} 唯一，同一台机器同一问题反复失败只累加次数，不会刷屏。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompatFixService {

    /** 待审有效期：过期自动作废，避免几个版本之后翻出旧工单误批。 */
    private static final int EXPIRE_DAYS = 7;

    private static final String OWNER_RECIPE = "RECIPE";
    private static final String OWNER_WORKSPACE = "WORKSPACE";

    private final CompatFixRequestMapper requestMapper;
    private final CompatFixEventMapper eventMapper;
    private final CompatFixReporterMapper reporterMapper;
    private final CompatFixApplyService applyService;
    private final ObjectMapper objectMapper;
    private final NoticeService noticeService;

    // ===================== 客户端：上报 / 查询 / 撤单 =====================

    /**
     * 客户端上报版本不兼容。
     *
     * <p>合并口径（多台机器撞到同一个问题只留一张单）：
     * <ul>
     *   <li>指纹只取「目标 + 运行时版本 + 冲突条目（包规格/要求区间）」的语义摘要，
     *       忽略日志原文、条目顺序、空白大小写——这些每台机器都不一样，放进指纹
     *       会把同一个根因拆成一堆工单；</li>
     *   <li>指纹命不中时，再按「同目标 + 同运行时」扫一遍语义等价的单，命中就收敛指纹，
     *       把上线前已经分开的历史重复单也合并回来；</li>
     *   <li>合并到的那张单保持原状态与审核意见，被合并的单落 WITHDRAWN 并注明「已合并到 #id」，
     *       设备上报明细迁移过去，报告次数累加。</li>
     * </ul>
     *
     * <p>幂等口径：同一指纹若已是 PENDING，只累加次数并刷新最后上报时间；
     * 若已落到终态（被驳回/已过期/已生效后仍失败），则重新打开为 PENDING，
     * 并由轨迹记一笔「重新提交」，让管理员知道问题复发了。
     */
    @Transactional
    public CompatFixVO submit(CompatFixSubmitRequest req) {
        String targetType = normalizeTargetType(req.getTargetType());
        String targetCode = requireText(req.getTargetCode(), "targetCode");
        String runtime = requireText(req.getRuntimeVersion(), "runtimeVersion");
        if (req.getIssues() == null || req.getIssues().isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "issues 不能为空：请带上冲突条目");
        }
        LocalDateTime now = LocalDateTime.now();
        String fingerprint = fingerprint(targetType, targetCode, runtime, req.getIssues());

        CompatFixRequest existing = findByFingerprint(fingerprint);
        if (existing == null) {
            existing = findSemanticDuplicate(targetType, targetCode, runtime, req.getIssues());
            if (existing != null) {
                // 收敛到规范指纹，后续同问题的上报直接命中唯一索引。
                existing.setFingerprint(fingerprint);
            }
        }
        if (existing == null) {
            CompatFixRequest row = new CompatFixRequest();
            row.setFingerprint(fingerprint);
            row.setStatus(CompatFixStatus.PENDING.name());
            row.setTargetType(targetType);
            row.setTargetCode(targetCode);
            row.setProfileCode(nullToEmpty(req.getProfileCode()));
            row.setClientId(nullToEmpty(req.getClientId()));
            row.setClientUser(nullToEmpty(req.getClientUser()));
            row.setRuntimeVersion(runtime);
            row.setDetectedIssues(writeJson(req.getIssues()));
            row.setProposal(writeJson(suggestProposal(targetType, targetCode, runtime, req.getIssues())));
            row.setAppliedSummary("");
            row.setReportCount(1);
            row.setAffectedClients(1);
            row.setExpireTime(now.plusDays(EXPIRE_DAYS));
            row.setLastReportTime(now);
            row.setCreateTime(now);
            row.setUpdateTime(now);
            requestMapper.insert(row);
            upsertReporter(row.getId(), req, now);
            recordEvent(row.getId(), null, CompatFixStatus.PENDING, "CLIENT",
                    nullToEmpty(req.getClientId()), nullToEmpty(req.getClientUser()), "客户端上报版本不兼容");
            return toVO(row, false);
        }

        // 同一问题可能已经存在多张单（旧指纹算法 / 早期偶发重复），先合并再更新。
        mergeDuplicates(existing, req, targetType, targetCode, runtime);

        CompatFixStatus status = CompatFixStatus.of(existing.getStatus());
        CompatFixStatus before = status;
        existing.setReportCount((existing.getReportCount() == null ? 0 : existing.getReportCount()) + 1);
        existing.setLastReportTime(now);
        existing.setUpdateTime(now);
        existing.setClientId(nullToEmpty(req.getClientId()));
        existing.setClientUser(nullToEmpty(req.getClientUser()));
        if (status.isTerminal() || status == CompatFixStatus.APPLY_FAILED) {
            // 复发：重新开单，但保留上一次的审核意见，供管理员对照。
            existing.setStatus(CompatFixStatus.PENDING.name());
            existing.setExpireTime(now.plusDays(EXPIRE_DAYS));
            existing.setProposal(writeJson(suggestProposal(targetType, targetCode, runtime, req.getIssues())));
        }
        requestMapper.updateById(existing);
        upsertReporter(existing.getId(), req, now);
        existing.setAffectedClients(countReporters(existing.getId()));
        requestMapper.updateById(existing);
        if (before.name().equals(existing.getStatus())) {
            recordEvent(existing.getId(), before, before, "CLIENT",
                    nullToEmpty(req.getClientId()), nullToEmpty(req.getClientUser()),
                    "重复上报（第 " + existing.getReportCount() + " 次，共 "
                            + existing.getAffectedClients() + " 台设备）");
        } else {
            recordEvent(existing.getId(), before, CompatFixStatus.PENDING, "CLIENT",
                    nullToEmpty(req.getClientId()), nullToEmpty(req.getClientUser()), "问题复发，重新开单");
        }
        return toVO(existing, false);
    }

    // ===================== 多客户端合并 / 设备明细 =====================

    private CompatFixRequest findByFingerprint(String fingerprint) {
        QueryWrapper<CompatFixRequest> qw = new QueryWrapper<>();
        qw.eq("fingerprint", fingerprint);
        return requestMapper.selectOne(qw);
    }

    /**
     * 指纹未命中时按语义找同一条单：同目标 + 同运行时版本 + 冲突条目等价。
     * 用于把「旧指纹算法」或早期偶发重复产生的多张单并回一张。
     */
    private CompatFixRequest findSemanticDuplicate(String targetType, String targetCode,
                                                   String runtime, List<CompatFixSubmitRequest.Issue> issues) {
        String key = semanticKey(issues);
        QueryWrapper<CompatFixRequest> qw = new QueryWrapper<>();
        qw.eq("target_type", targetType);
        qw.eq("target_code", targetCode);
        qw.eq("runtime_version", runtime);
        qw.orderByAsc("create_time");
        qw.last("LIMIT 20");
        for (CompatFixRequest row : requestMapper.selectList(qw)) {
            if (key.equals(semanticKey(readIssues(row.getDetectedIssues())))) {
                return row;
            }
        }
        return null;
    }

    /**
     * 把同目标同运行时的其它语义等价工单合并进 keep，被合并的单落 WITHDRAWN。
     *
     * <p>只合并 PENDING / APPLY_FAILED 的重复单：已批准或已生效的单可能改过数据，
     * 静默合并会丢掉审核记录；它们在下次上报时走各自的复发流程即可。
     */
    private void mergeDuplicates(CompatFixRequest keep, CompatFixSubmitRequest req,
                                 String targetType, String targetCode, String runtime) {
        String key = semanticKey(req.getIssues());
        QueryWrapper<CompatFixRequest> qw = new QueryWrapper<>();
        qw.eq("target_type", targetType);
        qw.eq("target_code", targetCode);
        qw.eq("runtime_version", runtime);
        qw.in("status", CompatFixStatus.PENDING.name(), CompatFixStatus.APPLY_FAILED.name());
        qw.ne("id", keep.getId());
        for (CompatFixRequest sibling : requestMapper.selectList(qw)) {
            // SQL 已按 id 排除自己（防御式再判一次：id 为空或查询条件失效时不能把自己并进去）。
            if (sibling.getId() != null && sibling.getId().equals(keep.getId())) {
                continue;
            }
            if (!key.equals(semanticKey(readIssues(sibling.getDetectedIssues())))) {
                continue;
            }
            int siblingReports = sibling.getReportCount() == null ? 0 : sibling.getReportCount();
            keep.setReportCount((keep.getReportCount() == null ? 0 : keep.getReportCount()) + siblingReports);
            migrateReporters(sibling.getId(), keep.getId());
            CompatFixStatus from = CompatFixStatus.of(sibling.getStatus());
            sibling.setStatus(CompatFixStatus.WITHDRAWN.name());
            sibling.setUpdateTime(LocalDateTime.now());
            requestMapper.updateById(sibling);
            recordEvent(sibling.getId(), from, CompatFixStatus.WITHDRAWN, "SYSTEM", "", "system",
                    "已自动合并至工单 #" + keep.getId());
            recordEvent(keep.getId(), CompatFixStatus.of(keep.getStatus()), CompatFixStatus.of(keep.getStatus()),
                    "SYSTEM", "", "system",
                    "自动合并重复工单 #" + sibling.getId() + "（并入 " + siblingReports + " 次上报）");
        }
    }

    /** 把 from 单的设备明细搬到 to 单；同一设备已在 to 单里则累加次数。 */
    private void migrateReporters(Long fromRequestId, Long toRequestId) {
        QueryWrapper<CompatFixReporter> qw = new QueryWrapper<>();
        qw.eq("request_id", fromRequestId);
        for (CompatFixReporter r : reporterMapper.selectList(qw)) {
            QueryWrapper<CompatFixReporter> exist = new QueryWrapper<>();
            exist.eq("request_id", toRequestId).eq("client_id", r.getClientId());
            CompatFixReporter target = reporterMapper.selectOne(exist);
            if (target == null) {
                r.setRequestId(toRequestId);
                r.setUpdateTime(LocalDateTime.now());
                reporterMapper.updateById(r);
            } else {
                target.setReportCount((target.getReportCount() == null ? 0 : target.getReportCount())
                        + (r.getReportCount() == null ? 0 : r.getReportCount()));
                if (r.getLastReportTime() != null && (target.getLastReportTime() == null
                        || r.getLastReportTime().isAfter(target.getLastReportTime()))) {
                    target.setLastReportTime(r.getLastReportTime());
                    target.setLastError(r.getLastError());
                }
                target.setUpdateTime(LocalDateTime.now());
                reporterMapper.updateById(target);
                reporterMapper.deleteById(r.getId());
            }
        }
    }

    /** 记录/累加一台设备的上报；clientId 缺失时统一记 unknown（仍算一台）。 */
    private void upsertReporter(Long requestId, CompatFixSubmitRequest req, LocalDateTime now) {
        String clientId = nullToEmpty(req.getClientId());
        if (clientId.isEmpty()) {
            clientId = "unknown";
        }
        String lastError = "";
        if (req.getIssues() != null && !req.getIssues().isEmpty() && req.getIssues().get(0) != null) {
            String msg = req.getIssues().get(0).getErrorMessage();
            lastError = msg == null ? "" : msg.substring(0, Math.min(500, msg.length()));
        }
        QueryWrapper<CompatFixReporter> qw = new QueryWrapper<>();
        qw.eq("request_id", requestId).eq("client_id", clientId);
        CompatFixReporter existing = reporterMapper.selectOne(qw);
        if (existing == null) {
            CompatFixReporter r = new CompatFixReporter();
            r.setRequestId(requestId);
            r.setClientId(clientId);
            r.setClientUser(nullToEmpty(req.getClientUser()));
            r.setProfileCode(nullToEmpty(req.getProfileCode()));
            r.setReportCount(1);
            r.setFirstReportTime(now);
            r.setLastReportTime(now);
            r.setLastError(lastError);
            r.setCreateTime(now);
            r.setUpdateTime(now);
            reporterMapper.insert(r);
        } else {
            existing.setReportCount((existing.getReportCount() == null ? 0 : existing.getReportCount()) + 1);
            existing.setLastReportTime(now);
            existing.setClientUser(nullToEmpty(req.getClientUser()));
            existing.setProfileCode(nullToEmpty(req.getProfileCode()));
            existing.setLastError(lastError);
            existing.setUpdateTime(now);
            reporterMapper.updateById(existing);
        }
    }

    private int countReporters(Long requestId) {
        QueryWrapper<CompatFixReporter> qw = new QueryWrapper<>();
        qw.eq("request_id", requestId);
        Long n = reporterMapper.selectCount(qw);
        return n == null ? 0 : n.intValue();
    }

    /**
     * 冲突条目的语义摘要：只留「包规格 + 要求区间」，排序去重、忽略空白与大小写。
     * 日志原文、条目顺序、目标声明这些每台机器都不同，不能进指纹，否则永远合不上。
     */
    private static String semanticKey(List<CompatFixSubmitRequest.Issue> issues) {
        if (issues == null) {
            return "";
        }
        return issues.stream()
                .filter(java.util.Objects::nonNull)
                .map(i -> normalizePart(i.getSpec()) + "|" + normalizePart(i.getRequiredRange()))
                .filter(s -> !s.equals("|"))
                .distinct()
                .sorted()
                .reduce((a, b) -> a + ";" + b)
                .orElse("");
    }

    private static String normalizePart(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }

    /** 客户端按目标查最近一张工单，用于在 UI 上显示「已上报/已批准/已生效」。 */
    public CompatFixVO findLatestForClient(String targetType, String targetCode) {
        QueryWrapper<CompatFixRequest> qw = new QueryWrapper<>();
        qw.eq("target_type", normalizeTargetType(targetType));
        qw.eq("target_code", targetCode == null ? "" : targetCode.trim());
        qw.orderByDesc("update_time");
        qw.last("LIMIT 1");
        CompatFixRequest row = requestMapper.selectOne(qw);
        return row == null ? null : toVO(row, false);
    }

    /**
     * 本机上报过的工单（分页），供客户端「我的版本修正工单」面板使用。
     *
     * <p>口径是「本机是上报方之一」而不是「这张单只有本机」：同一工单可能由多台设备
     * 合并而来，本机报过就该看到它的处理进度，也才能在自己已经能处理时撤单。
     * 按 {@code update_time} 倒序，最近有动静的排前面。
     */
    public PageResult<CompatFixVO> pageMine(String clientId, String status, int page, int size) {
        String cid = clientId == null ? "" : clientId.trim();
        if (cid.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "clientId 不能为空");
        }
        expireStale();
        int pageNo = Math.max(1, page);
        int pageSize = Math.max(1, Math.min(size <= 0 ? 10 : size, 100));
        QueryWrapper<CompatFixReporter> rqw = new QueryWrapper<>();
        rqw.select("DISTINCT request_id").eq("client_id", cid);
        List<Long> ids = new ArrayList<>();
        for (CompatFixReporter reporter : reporterMapper.selectList(rqw)) {
            if (reporter.getRequestId() != null) {
                ids.add(reporter.getRequestId());
            }
        }
        if (ids.isEmpty()) {
            return new PageResult<>(new ArrayList<>(), 0, pageNo, pageSize);
        }
        QueryWrapper<CompatFixRequest> qw = new QueryWrapper<>();
        qw.in("id", ids);
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            qw.eq("status", status.trim().toUpperCase(Locale.ROOT));
        }
        long total = requestMapper.selectCount(qw);
        qw.orderByDesc("update_time").orderByDesc("id");
        qw.last("LIMIT " + pageSize + " OFFSET " + ((long) (pageNo - 1) * pageSize));
        List<CompatFixVO> out = new ArrayList<>();
        for (CompatFixRequest row : requestMapper.selectList(qw)) {
            out.add(toVO(row, false));
        }
        return new PageResult<>(out, total, pageNo, pageSize);
    }

    /** 客户端撤单：只有 PENDING 能撤，避免撤掉已生效的变更。 */
    @Transactional
    public CompatFixVO withdraw(Long id, String clientId) {
        CompatFixRequest row = mustFind(id);
        CompatFixStatus from = CompatFixStatus.of(row.getStatus());
        transit(row, from, CompatFixStatus.WITHDRAWN, "CLIENT", clientId, clientId, "客户端撤单");
        row.setUpdateTime(LocalDateTime.now());
        requestMapper.updateById(row);
        return toVO(row, true);
    }

    // ===================== 管控端：列表 / 审核 / 重试生效 =====================

    /** 列表（默认把过期工单顺手落成 EXPIRED，保证展示的状态与库内一致）。 */
    /** 待审核工单数：菜单角标用，只统计 PENDING（EXPIRE 先跑一遍避免把过期单算进待办）。 */
    public long countPending() {
        expireStale();
        return requestMapper.selectCount(new QueryWrapper<CompatFixRequest>()
                .eq("status", CompatFixStatus.PENDING.name()));
    }

    public List<CompatFixVO> list(String status, String targetType, String keyword, int limit) {
        expireStale();
        QueryWrapper<CompatFixRequest> qw = new QueryWrapper<>();
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            qw.eq("status", status.trim().toUpperCase(Locale.ROOT));
        }
        if (targetType != null && !targetType.isBlank()) {
            qw.eq("target_type", normalizeTargetType(targetType));
        }
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like("target_code", keyword.trim()).or().like("client_id", keyword.trim()));
        }
        qw.orderByDesc("create_time");
        qw.last("LIMIT " + Math.max(1, Math.min(limit <= 0 ? 200 : limit, 500)));
        List<CompatFixVO> out = new ArrayList<>();
        for (CompatFixRequest row : requestMapper.selectList(qw)) {
            out.add(toVO(row, false));
        }
        return out;
    }

    public CompatFixVO detail(Long id) {
        return toVO(mustFind(id), true);
    }

    /**
     * 审核：APPROVE 会真正落数据（PENDING → APPROVED → APPLIED），REJECT 只改状态。
     *
     * <p>批准是一个事务：先记 APPROVED 轨迹，再改目录数据，最后落 APPLIED；
     * 任一环节失败整笔回滚，工单停在 APPLY_FAILED（用 {@code /apply} 重试），
     * 绝不会出现「已批准但没改成功」还被当成已完成的情况。
     */
    @Transactional
    public CompatFixVO review(Long id, CompatFixReviewRequest req, OidcPrincipal principal) {
        String action = req == null || req.getAction() == null
                ? "" : req.getAction().trim().toUpperCase(Locale.ROOT);
        CompatFixRequest row = mustFind(id);
        CompatFixStatus from = CompatFixStatus.of(row.getStatus());

        if ("REJECT".equals(action)) {
            transit(row, from, CompatFixStatus.REJECTED, "ADMIN", principal.stableId(), principal.operatorName(),
                    req.getComment() == null ? "管理员驳回" : req.getComment());
            row.setReviewerSub(principal.stableId());
            row.setReviewerName(principal.operatorName());
            row.setReviewComment(req.getComment());
            row.setReviewTime(LocalDateTime.now());
            row.setUpdateTime(LocalDateTime.now());
            requestMapper.updateById(row);
            notifyReporters(row, "版本修正工单被驳回",
                    "目标「" + row.getTargetCode() + "」的版本兼容修正被驳回"
                            + (req.getComment() == null || req.getComment().isBlank()
                            ? "。" : "：" + req.getComment() + "。")
                            + " 可检查本机 dsh 版本后重新上报。",
                    "WARN", "NONE");
            return toVO(row, true);
        }
        if (!"APPROVE".equals(action)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "action 只能是 APPROVE 或 REJECT");
        }

        if (from != CompatFixStatus.PENDING && from != CompatFixStatus.APPLY_FAILED) {
            throw new BizException(ErrorCode.COMPAT_FIX_STATE_INVALID,
                    "工单当前状态 " + from + " 不可批准，只允许 PENDING / APPLY_FAILED");
        }
        // 审核人可修订建议；修订后同样要过区间合法性校验。
        if (req.getProposal() != null) {
            row.setProposal(writeJson(req.getProposal()));
        }
        CompatFixProposal proposal = readProposal(row.getProposal());
        validateProposal(proposal);

        CompatFixStatus approved = CompatFixStatus.APPROVED;
        transit(row, from, approved, "ADMIN", principal.stableId(), principal.operatorName(),
                req.getComment() == null ? "管理员批准" : req.getComment());
        row.setReviewerSub(principal.stableId());
        row.setReviewerName(principal.operatorName());
        row.setReviewComment(req.getComment());
        row.setReviewTime(LocalDateTime.now());
        requestMapper.updateById(row);

        try {
            String summary = applyService.apply(row.getTargetType(), row.getTargetCode(), proposal);
            row.setAppliedSummary(summary);
            row.setApplyTime(LocalDateTime.now());
            transit(row, approved, CompatFixStatus.APPLIED, "ADMIN", principal.stableId(),
                    principal.operatorName(), "已生效：" + summary);
            row.setUpdateTime(LocalDateTime.now());
            requestMapper.updateById(row);
            notifyReporters(row, "版本修正已生效",
                    "目标「" + row.getTargetCode() + "」的兼容区间已更新（" + summary + "），"
                            + "现在可以重新尝试安装。",
                    "SUCCESS", "RETRY_INSTALL");
        } catch (RuntimeException e) {
            // 数据变更在 applyService 的独立事务里已回滚；这里把工单落 APPLY_FAILED 并提交，
            // 绝不把它伪装成「已批准」——管理员可在 /apply 重试。
            row.setStatus(CompatFixStatus.APPLY_FAILED.name());
            row.setAppliedSummary("生效失败：" + e.getMessage());
            row.setUpdateTime(LocalDateTime.now());
            requestMapper.updateById(row);
            recordEvent(row.getId(), approved, CompatFixStatus.APPLY_FAILED, "SYSTEM", "",
                    "system", "生效失败：" + e.getMessage());
            notifyReporters(row, "版本修正生效失败",
                    "目标「" + row.getTargetCode() + "」已批准但写入目录失败，管理员会重试，"
                            + "暂时不要重复上报。",
                    "WARN", "NONE");
        }
        return toVO(row, true);
    }

    /** 生效失败后重试（不改审批人，只重跑数据变更）。 */
    @Transactional
    public CompatFixVO retryApply(Long id, OidcPrincipal principal) {
        CompatFixRequest row = mustFind(id);
        CompatFixStatus from = CompatFixStatus.of(row.getStatus());
        if (from != CompatFixStatus.APPLY_FAILED && from != CompatFixStatus.APPROVED) {
            throw new BizException(ErrorCode.COMPAT_FIX_STATE_INVALID,
                    "只有 APPLY_FAILED / APPROVED 可重试生效，当前 " + from);
        }
        CompatFixProposal proposal = readProposal(row.getProposal());
        validateProposal(proposal);
        try {
            String summary = applyService.apply(row.getTargetType(), row.getTargetCode(), proposal);
            row.setAppliedSummary(summary);
            row.setApplyTime(LocalDateTime.now());
            transit(row, from, CompatFixStatus.APPLIED, "ADMIN", principal.stableId(), principal.operatorName(),
                    "重试生效成功：" + summary);
            notifyReporters(row, "版本修正已生效",
                    "目标「" + row.getTargetCode() + "」的兼容区间已更新，现在可以重新尝试安装。",
                    "SUCCESS", "RETRY_INSTALL");
        } catch (RuntimeException e) {
            // 仍是 APPLY_FAILED，可继续重试；把最新失败原因写进摘要便于排查。
            row.setAppliedSummary("生效失败：" + e.getMessage());
            recordEvent(row.getId(), from, from, "SYSTEM", "", "system", "重试生效失败：" + e.getMessage());
            row.setStatus(from.name());
        }
        row.setUpdateTime(LocalDateTime.now());
        requestMapper.updateById(row);
        return toVO(row, true);
    }

    /** 超时作废：PENDING / APPLY_FAILED 超过 expire_time 落 EXPIRED。 */
    @Transactional
    public int expireStale() {
        QueryWrapper<CompatFixRequest> qw = new QueryWrapper<>();
        qw.in("status", CompatFixStatus.PENDING.name(), CompatFixStatus.APPLY_FAILED.name());
        qw.lt("expire_time", LocalDateTime.now());
        List<CompatFixRequest> stale = requestMapper.selectList(qw);
        int n = 0;
        for (CompatFixRequest row : stale) {
            CompatFixStatus from = CompatFixStatus.of(row.getStatus());
            if (!from.canTransitTo(CompatFixStatus.EXPIRED)) {
                continue;
            }
            row.setStatus(CompatFixStatus.EXPIRED.name());
            row.setUpdateTime(LocalDateTime.now());
            requestMapper.updateById(row);
            recordEvent(row.getId(), from, CompatFixStatus.EXPIRED, "SYSTEM", "", "system", "超时未审，自动作废");
            notifyReporters(row, "版本修正工单已过期",
                    "目标「" + row.getTargetCode() + "」的工单超过 7 天未审核，已自动作废；"
                            + "如仍不兼容请重新上报。",
                    "INFO", "NONE");
            n++;
        }
        return n;
    }

    /**
     * 通知这张工单涉及的所有客户端。
     *
     * <p>同一个问题会被多台机器分别撞到（工单按语义指纹合并），所以不能只通知
     * 主设备：所有在 {@code tbl_compat_fix_reporter} 里出现过的 clientId 都要收，
     * 否则其余机器永远等不到「已生效」的提示。
     */
    private void notifyReporters(CompatFixRequest row, String title, String content,
                                 String level, String clientAction) {
        try {
            List<CompatFixReporter> reporters = reporterMapper.selectList(
                    new QueryWrapper<CompatFixReporter>().eq("request_id", row.getId()));
            java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>();
            for (CompatFixReporter reporter : reporters) {
                if (reporter.getClientId() != null && !reporter.getClientId().isBlank()) {
                    ids.add(reporter.getClientId());
                }
            }
            if (row.getClientId() != null && !row.getClientId().isBlank()) {
                ids.add(row.getClientId());
            }
            for (String clientId : ids) {
                noticeService.notifyClient(clientId, title, content, "COMPAT", level, clientAction,
                        "COMPAT_FIX", String.valueOf(row.getId()));
            }
        } catch (Exception e) {
            log.debug("[CompatFix] 通知上报设备失败 id={} err={}", row.getId(), e.getMessage());
        }
    }


    // ===================== 建议生成 =====================

    /**
     * 建议改法：把每个冲突条目的安装规格里 pin 的版本换成客户端实际运行时版本。
     *
     * <p>只做「同名包换版本」这一种最保守的改法：不改包、不改顺序、不引入新依赖；
     * 区间目标按运行时版本推一个「本批内」的上界，管理员可以改成别的。
     */
    private CompatFixProposal suggestProposal(String targetType, String targetCode, String runtime,
                                             List<CompatFixSubmitRequest.Issue> issues) {
        CompatFixProposal proposal = new CompatFixProposal();
        for (CompatFixSubmitRequest.Issue issue : issues) {
            if (issue == null || isBlank(issue.getSpec())) {
                continue;
            }
            String spec = issue.getSpec().trim();
            String replaced = replaceVersion(spec, runtime);
            if (replaced == null || replaced.equals(spec)) {
                continue;
            }
            CompatFixProposal.Patch patch = new CompatFixProposal.Patch();
            patch.setFromSpec(spec);
            patch.setToSpec(replaced);
            proposal.getAssetPatches().add(patch);
        }
        proposal.setTargetRange(suggestRange(runtime));
        proposal.setNote("客户端运行时 dsh " + runtime + "；按同名包换版本的建议，仅替换冲突条目，"
                + "目标 " + targetType + " " + targetCode);
        return proposal;
    }

    /** {@code @scope/name@0.2.0-rc.2} → {@code @scope/name@0.2.2-rc.5}；无版本段返回 null。 */
    private static String replaceVersion(String spec, String runtime) {
        if (spec.startsWith("git+") || spec.startsWith("file:") || spec.startsWith("http")) {
            return null;
        }
        int at = spec.lastIndexOf('@');
        if (at <= 0) {
            return null;
        }
        String pkg = spec.substring(0, at);
        String version = spec.substring(at + 1);
        if (version.isBlank() || version.contains("/") || version.contains(":")) {
            return null;
        }
        return pkg + "@" + runtime;
    }

    /** 由运行时版本推区间：0.2.2-rc.5 → {@code >=0.2.2-rc.5 <0.2.3}；0.2.2 → {@code >=0.2.2 <0.2.3}。 */
    private static String suggestRange(String runtime) {
        DshVersionRange.Version v;
        try {
            v = DshVersionRange.Version.parse(runtime);
        } catch (RuntimeException e) {
            return ">=" + runtime;
        }
        // 上界收到下一个 minor：0.2.x 这批包里 base/web-app 都要求同一版本，跨 minor 必然不兼容。
        return ">=" + runtime + " <" + v.major() + "." + (v.minor() + 1) + ".0";
    }

    // ===================== 内部工具 =====================

    private void validateProposal(CompatFixProposal proposal) {
        if (proposal == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "工单没有可用的修正建议");
        }
        boolean empty = proposal.getAssetPatches().stream()
                .allMatch(p -> p == null || isBlank(p.getFromSpec()) || isBlank(p.getToSpec())
                        || p.getFromSpec().equals(p.getToSpec()));
        if (empty && isBlank(proposal.getTargetRange())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "修正建议为空，无可生效内容");
        }
        if (!isBlank(proposal.getTargetRange())) {
            try {
                DshVersionRange.parse(proposal.getTargetRange());
            } catch (RuntimeException e) {
                throw new BizException(ErrorCode.PARAM_INVALID, "目标 dsh 版本区间不合法：" + proposal.getTargetRange());
            }
        }
    }

    private void transit(CompatFixRequest row, CompatFixStatus from, CompatFixStatus to,
                         String actorType, String actorId, String actorName, String comment) {
        if (!from.canTransitTo(to)) {
            throw new BizException(ErrorCode.COMPAT_FIX_STATE_INVALID,
                    "状态 " + from + " 不能转到 " + to);
        }
        row.setStatus(to.name());
        recordEvent(row.getId(), from, to, actorType, actorId, actorName, comment);
    }

    private void recordEvent(Long requestId, CompatFixStatus from, CompatFixStatus to,
                             String actorType, String actorId, String actorName, String comment) {
        CompatFixEvent e = new CompatFixEvent();
        e.setRequestId(requestId);
        e.setFromStatus(from == null ? null : from.name());
        e.setToStatus(to.name());
        e.setActorType(actorType);
        e.setActorId(nullToEmpty(actorId));
        e.setActorName(nullToEmpty(actorName));
        e.setComment(comment == null ? "" : comment);
        e.setCreateTime(LocalDateTime.now());
        eventMapper.insert(e);
    }

    private CompatFixRequest mustFind(Long id) {
        CompatFixRequest row = id == null ? null : requestMapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.COMPAT_FIX_NOT_FOUND, "版本修正工单不存在");
        }
        return row;
    }

    private static String normalizeTargetType(String targetType) {
        String t = targetType == null ? "" : targetType.trim().toUpperCase(Locale.ROOT);
        if (OWNER_RECIPE.equals(t) || OWNER_WORKSPACE.equals(t)) {
            return t;
        }
        throw new BizException(ErrorCode.PARAM_INVALID, "targetType 只能是 RECIPE 或 WORKSPACE");
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, field + " 不能为空");
        }
        return value.trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    /**
     * 工单指纹：目标 + 运行时版本 + 冲突条目语义摘要的 SHA-256。
     *
     * <p>刻意<b>不含</b> clientId、日志原文与条目顺序：同一个根因会被多台机器各自撞到，
     * 带上这些差异就等于给每台机器开一张新单，合并也就无从谈起。
     */
    private String fingerprint(String targetType, String targetCode, String runtime,
                               List<CompatFixSubmitRequest.Issue> issues) {
        String raw = targetType + "|" + targetCode + "|" + runtime + "|" + semanticKey(issues);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("序列化失败: " + e.getMessage(), e);
        }
    }

    private List<CompatFixSubmitRequest.Issue> readIssues(String json) {
        if (isBlank(json)) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<CompatFixSubmitRequest.Issue>>() {
            });
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private CompatFixProposal readProposal(String json) {
        if (isBlank(json)) {
            return new CompatFixProposal();
        }
        try {
            return objectMapper.readValue(json, CompatFixProposal.class);
        } catch (Exception e) {
            return new CompatFixProposal();
        }
    }

    private CompatFixVO toVO(CompatFixRequest row, boolean withEvents) {
        CompatFixVO vo = new CompatFixVO();
        vo.setId(row.getId());
        vo.setStatus(row.getStatus());
        vo.setStatusLabel(statusLabel(row.getStatus()));
        vo.setTargetType(row.getTargetType());
        vo.setTargetCode(row.getTargetCode());
        vo.setProfileCode(row.getProfileCode());
        vo.setClientId(row.getClientId());
        vo.setClientUser(row.getClientUser());
        vo.setRuntimeVersion(row.getRuntimeVersion());
        vo.setAppliedSummary(row.getAppliedSummary());
        vo.setReportCount(row.getReportCount());
        vo.setAffectedClients(row.getAffectedClients() == null ? 1 : row.getAffectedClients());
        vo.setReviewerSub(row.getReviewerSub());
        vo.setReviewerName(row.getReviewerName());
        vo.setReviewComment(row.getReviewComment());
        vo.setReviewTime(row.getReviewTime());
        vo.setApplyTime(row.getApplyTime());
        vo.setExpireTime(row.getExpireTime());
        vo.setCreateTime(row.getCreateTime());
        vo.setUpdateTime(row.getUpdateTime());
        for (CompatFixSubmitRequest.Issue issue : readIssues(row.getDetectedIssues())) {
            CompatFixVO.Item item = new CompatFixVO.Item();
            item.setSpec(issue.getSpec());
            item.setRequiredRange(issue.getRequiredRange());
            item.setTargetRange(issue.getTargetRange());
            item.setErrorMessage(issue.getErrorMessage());
            vo.getIssues().add(item);
        }
        CompatFixProposal proposal = readProposal(row.getProposal());
        CompatFixVO.Proposal p = new CompatFixVO.Proposal();
        p.setTargetRange(proposal.getTargetRange());
        p.setNote(proposal.getNote());
        for (CompatFixProposal.Patch patch : proposal.getAssetPatches()) {
            CompatFixVO.Patch vp = new CompatFixVO.Patch();
            vp.setFromSpec(patch.getFromSpec());
            vp.setToSpec(patch.getToSpec());
            p.getAssetPatches().add(vp);
        }
        vo.setProposal(p);
        if (withEvents) {
            QueryWrapper<CompatFixReporter> rqw = new QueryWrapper<>();
            rqw.eq("request_id", row.getId());
            rqw.orderByDesc("last_report_time");
            List<CompatFixVO.Reporter> reporters = new ArrayList<>();
            for (CompatFixReporter r : reporterMapper.selectList(rqw)) {
                CompatFixVO.Reporter vr = new CompatFixVO.Reporter();
                vr.setClientId(r.getClientId());
                vr.setClientUser(r.getClientUser());
                vr.setProfileCode(r.getProfileCode());
                vr.setReportCount(r.getReportCount());
                vr.setFirstReportTime(r.getFirstReportTime());
                vr.setLastReportTime(r.getLastReportTime());
                vr.setLastError(r.getLastError());
                reporters.add(vr);
            }
            vo.setReporters(reporters);
            QueryWrapper<CompatFixEvent> qw = new QueryWrapper<>();
            qw.eq("request_id", row.getId());
            qw.orderByAsc("id");
            List<CompatFixVO.Event> events = new ArrayList<>();
            for (CompatFixEvent e : eventMapper.selectList(qw)) {
                CompatFixVO.Event ve = new CompatFixVO.Event();
                ve.setFromStatus(e.getFromStatus());
                ve.setToStatus(e.getToStatus());
                ve.setActorType(e.getActorType());
                ve.setActorName(e.getActorName());
                ve.setComment(e.getComment());
                ve.setCreateTime(e.getCreateTime());
                events.add(ve);
            }
            vo.setEvents(events);
        }
        return vo;
    }

    private static String statusLabel(String status) {
        CompatFixStatus s = CompatFixStatus.of(status);
        return switch (s) {
            case PENDING -> "待审核";
            case APPROVED -> "已批准（待生效）";
            case APPLIED -> "已生效";
            case APPLY_FAILED -> "生效失败";
            case REJECTED -> "已驳回";
            case WITHDRAWN -> "已撤单";
            case EXPIRED -> "过期作废";
        };
    }
}
