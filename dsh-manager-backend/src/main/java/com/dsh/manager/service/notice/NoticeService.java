package com.dsh.manager.service.notice;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.NoticeCreateRequest;
import com.dsh.manager.domain.dto.NoticeQueryCondition;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.entity.Notice;
import com.dsh.manager.domain.vo.NoticeReadersVO;
import com.dsh.manager.domain.vo.NoticeVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.ClientSessionReportMapper;
import com.dsh.manager.repository.NoticeMapper;
import com.dsh.manager.repository.NoticeReadMapper;
import com.dsh.manager.repository.UserGroupMapper;
import com.dsh.manager.repository.UserGroupMemberMapper;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.push.CentrifugoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 站内通知：公告 + 定向通知（个人 / 客户端）+ 未读与已读状态。
 *
 * <p>三条硬约束：
 * <ol>
 *   <li><b>写通知不能打挂业务</b>：对外暴露的 {@code notifyXxx} 全部吞异常只告警，
 *       审批通过、账号停用这类主流程不会因为通知表不可用而失败；</li>
 *   <li><b>读通知必须按读者过滤</b>：ALL / USER(sub) / CLIENT(clientId) 三类并集，
 *       查询条件集中在 {@link #visibleWrapper}，避免各处漏写越权；</li>
 *   <li><b>已读按端独立</b>：reader 是 sub 或 clientId，管控端点已读不影响客户端未读数。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NoticeService {

    /** 类目中文名；前端不再自己维护一份映射。 */
    private static final Map<String, String> CATEGORY_LABELS = Map.of(
            "SYSTEM", "系统公告",
            "COMPAT", "版本修正",
            "PERMISSION", "权限变更",
            "ACCOUNT", "账号状态",
            "FEEDBACK", "用户反馈",
            "RELEASE", "发版通知");

    private final NoticeMapper noticeMapper;
    private final NoticeReadMapper readMapper;
    private final CentrifugoService centrifugoService;
    /** GROUP 范围：按组码取成员 sub，再展开到成员当前登录的设备。 */
    private final UserGroupMapper userGroupMapper;
    private final UserGroupMemberMapper userGroupMemberMapper;
    private final ClientSessionReportMapper clientSessionReportMapper;

    // ===== 管理端 =====

    /** 发布通知（管理端主动操作）：校验后立即落库并推送。 */
    @Transactional(rollbackFor = Exception.class)
    public NoticeVO create(NoticeCreateRequest req, OidcPrincipal publisher) {
        if (req == null || req.getTitle() == null || req.getTitle().isBlank()) {
            throw new ParamValidateException("通知标题不能为空");
        }
        String targetType = normalize(req.getTargetType(), "ALL").toUpperCase(Locale.ROOT);
        if (!List.of("ALL", "USER", "CLIENT", "GROUP").contains(targetType)) {
            throw new ParamValidateException("targetType 只能是 ALL/USER/CLIENT/GROUP");
        }
        String targetKey = req.getTargetKey() == null ? "" : req.getTargetKey().trim();
        if (!"ALL".equals(targetType) && targetKey.isEmpty()) {
            throw new ParamValidateException("定向通知必须指定 targetKey（用户 sub / clientId / 分组编码）");
        }
        if ("GROUP".equals(targetType) && userGroupMapper.selectByCode(targetKey) == null) {
            throw new ParamValidateException("分组不存在：" + targetKey);
        }
        Notice n = new Notice();
        n.setTitle(req.getTitle().trim());
        n.setContent(req.getContent() == null ? "" : req.getContent().trim());
        n.setCategory(normalize(req.getCategory(), "SYSTEM").toUpperCase(Locale.ROOT));
        n.setLevel(normalize(req.getLevel(), "INFO").toUpperCase(Locale.ROOT));
        n.setTargetType(targetType);
        n.setTargetKey("ALL".equals(targetType) ? "" : targetKey);
        n.setLinkPath(req.getLinkPath() == null ? "" : req.getLinkPath().trim());
        n.setClientAction(normalize(req.getClientAction(), "NONE").toUpperCase(Locale.ROOT));
        n.setBizType("NOTICE");
        n.setBizId("");
        n.setCreateTime(LocalDateTime.now());
        if (req.getExpireDays() != null && req.getExpireDays() > 0) {
            n.setExpireTime(LocalDateTime.now().plusDays(req.getExpireDays()));
        }
        if (publisher != null) {
            n.setPublisherSub(publisher.sub() == null ? "" : publisher.sub());
            n.setPublisherName(publisher.operatorName() == null ? "" : publisher.operatorName());
        }
        // 投递范围在入库前算一次：既用于推送频道展开，也落库成「该送到多少」，
        // 这样列表上的「已读 N 人 / M 台」有对照，能区分「没人读」和「没送到」。
        Delivery delivery = deliveryOf(targetType, n.getTargetKey());
        n.setPushUserCount(delivery.users());
        n.setPushClientCount(delivery.clients());
        noticeMapper.insert(n);
        publish(n, delivery);
        return toVO(n, null, null);
    }

    /** 管理端列表：标题/正文模糊搜索，带每条已读数。 */
    public PageResult<NoticeVO> page(NoticeQueryCondition cond) {
        NoticeQueryCondition c = cond == null ? new NoticeQueryCondition() : cond;
        QueryWrapper<Notice> qw = new QueryWrapper<>();
        String kw = c.normalizedKeyword();
        if (kw != null) {
            qw.and(w -> w.like("title", kw).or().like("content", kw));
        }
        String category = c.normalizedCategory();
        if (category != null) {
            qw.eq("category", category);
        }
        long total = noticeMapper.selectCount(qw);
        qw.orderByDesc("id");
        int size = c.size();
        qw.last("LIMIT " + (c.page() - 1) * size + "," + size);
        List<Notice> rows = noticeMapper.selectList(qw);

        Map<Long, ReadCounts> readCounts = loadReadCounts(rows);
        List<NoticeVO> out = new ArrayList<>(rows.size());
        for (Notice n : rows) {
            out.add(toVO(n, null, readCounts.getOrDefault(n.getId(), ReadCounts.EMPTY)));
        }
        return new PageResult<>(out, total, c.page(), size);
    }

    public void delete(Long id) {
        if (id == null) {
            throw new ParamValidateException("通知 id 不能为空");
        }
        int removed = noticeMapper.deleteById(id);
        if (removed == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "通知不存在：" + id);
        }
    }

    // ===== 读者视角（管控端 + 客户端） =====

    /**
     * 我的通知列表（分页）。
     *
     * @param reader   已读标识：管控端传 sub，客户端传 clientId（也可以传 "c:" + clientId 以示区分）
     * @param sub      当前登录用户 sub（客户端可能为空）
     * @param clientId 当前客户端 clientId（管控端为空）
     */
    public PageResult<NoticeVO> pageForReader(String reader, String sub, String clientId,
                                              boolean onlyUnread, int page, int size) {
        int p = Math.max(1, page);
        int s = Math.max(1, Math.min(size, 100));
        QueryWrapper<Notice> qw = visibleWrapper(sub, clientId);
        if (onlyUnread) {
            qw.apply("id NOT IN (SELECT notice_id FROM tbl_notice_read WHERE reader = {0})", reader);
        }
        long total = noticeMapper.selectCount(qw);
        qw.orderByDesc("id");
        qw.last("LIMIT " + (p - 1) * s + "," + s);
        List<Notice> rows = noticeMapper.selectList(qw);
        Set<Long> readIds = new HashSet<>();
        if (!rows.isEmpty()) {
            List<Long> ids = rows.stream().map(Notice::getId).toList();
            readIds.addAll(readMapper.listReadIds(reader, ids));
        }
        List<NoticeVO> out = new ArrayList<>(rows.size());
        for (Notice n : rows) {
            out.add(toVO(n, readIds.contains(n.getId()), null));
        }
        return new PageResult<>(out, total, p, s);
    }

    /** 客户端增量拉取：只要 id > sinceId 的通知，蓝牙式轮询用。 */
    public List<NoticeVO> feed(String reader, String sub, String clientId, Long sinceId, int limit) {
        QueryWrapper<Notice> qw = visibleWrapper(sub, clientId);
        if (sinceId != null && sinceId > 0) {
            qw.gt("id", sinceId);
        }
        qw.orderByDesc("id");
        qw.last("LIMIT " + Math.max(1, Math.min(limit, 50)));
        List<Notice> rows = noticeMapper.selectList(qw);
        Set<Long> readIds = new HashSet<>();
        if (!rows.isEmpty()) {
            readIds.addAll(readMapper.listReadIds(reader, rows.stream().map(Notice::getId).toList()));
        }
        List<NoticeVO> out = new ArrayList<>(rows.size());
        for (Notice n : rows) {
            out.add(toVO(n, readIds.contains(n.getId()), null));
        }
        return out;
    }

    public long unreadCount(String reader, String sub, String clientId) {
        return readMapper.countUnread(reader, sub, clientId);
    }

    public void markRead(String reader, Long noticeId, String readerType) {
        if (noticeId == null) {
            return;
        }
        readMapper.markRead(noticeId, reader, readerType);
    }

    public int markAllRead(String reader, String readerType, String sub, String clientId) {
        return readMapper.markAllRead(reader, readerType, sub, clientId);
    }

    /**
     * 已读明细：哪些账号、哪些设备读过，什么时候读的。
     *
     * <p>客户端读者会再关联该设备最近一次会话上报，补上使用者、部门与在线状态，
     * 否则运营只能看到一串 clientId，等于没看到「谁读过」。
     */
    public NoticeReadersVO readers(Long noticeId) {
        Notice n = noticeId == null ? null : noticeMapper.selectById(noticeId);
        if (n == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "通知不存在：" + noticeId);
        }
        NoticeReadersVO vo = new NoticeReadersVO();
        vo.setNoticeId(noticeId);
        vo.setTitle(n.getTitle());

        for (Map<String, Object> row : readMapper.listConsoleReaders(noticeId)) {
            NoticeReadersVO.ConsoleReader reader = new NoticeReadersVO.ConsoleReader();
            reader.setReader(text(row.get("reader")));
            reader.setUsername(text(row.get("username")));
            reader.setDisplayName(text(row.get("displayName")));
            reader.setReadTime(toTime(row.get("readTime")));
            vo.getConsoleReaders().add(reader);
        }
        for (Map<String, Object> row : readMapper.listClientReaders(noticeId)) {
            NoticeReadersVO.ClientReader reader = new NoticeReadersVO.ClientReader();
            reader.setReader(text(row.get("reader")));
            reader.setReadTime(toTime(row.get("readTime")));
            reader.setUserName(text(row.get("userName")));
            reader.setDepartment(text(row.get("department")));
            reader.setIp(text(row.get("ip")));
            reader.setDshStatus(text(row.get("dshStatus")));
            reader.setLastHeartbeatTime(toTime(row.get("lastHeartbeatTime")));
            vo.getClientReaders().add(reader);
        }
        vo.setConsoleTotal(vo.getConsoleReaders().size());
        vo.setClientTotal(vo.getClientReaders().size());
        return vo;
    }

    // ===== 业务侧调用的通知方法（失败只告警） =====

    /** 通知某个管控端用户（sub）。 */
    public void notifyUser(String sub, String title, String content, String category,
                           String level, String linkPath) {
        notify("USER", sub, title, content, category, level, linkPath, "NONE", "", "");
    }

    /** 通知某台客户端（clientId），可带联动动作。 */
    public void notifyClient(String clientId, String title, String content, String category,
                             String level, String clientAction, String bizType, String bizId) {
        notify("CLIENT", clientId, title, content, category, level, "", clientAction, bizType, bizId);
    }

    /** 全体公告。 */
    public void broadcast(String title, String content, String category, String level, String linkPath) {
        notify("ALL", "", title, content, category, level, linkPath, "NONE", "", "");
    }

    private void notify(String targetType, String targetKey, String title, String content,
                        String category, String level, String linkPath, String clientAction,
                        String bizType, String bizId) {
        try {
            if (targetKeyRequired(targetType) && (targetKey == null || targetKey.isBlank())) {
                log.debug("[Notice] 目标为空，跳过通知 type={} title={}", targetType, title);
                return;
            }
            Notice n = new Notice();
            n.setTitle(truncate(title, 200));
            n.setContent(truncate(content, 2000));
            n.setCategory(normalize(category, "SYSTEM").toUpperCase(Locale.ROOT));
            n.setLevel(normalize(level, "INFO").toUpperCase(Locale.ROOT));
            n.setTargetType(targetType);
            n.setTargetKey(targetKey == null ? "" : targetKey);
            n.setLinkPath(linkPath == null ? "" : linkPath);
            n.setClientAction(normalize(clientAction, "NONE").toUpperCase(Locale.ROOT));
            n.setBizType(bizType == null ? "" : bizType);
            n.setBizId(bizId == null ? "" : bizId);
            n.setCreateTime(LocalDateTime.now());
            Delivery delivery = deliveryOf(targetType, targetKey == null ? "" : targetKey);
            n.setPushUserCount(delivery.users());
            n.setPushClientCount(delivery.clients());
            noticeMapper.insert(n);
            publish(n, delivery);
        } catch (Exception e) {
            log.warn("[Notice] 写入通知失败（不影响业务）type={} key={} title={} err={}",
                    targetType, targetKey, title, e.getMessage());
        }
    }

    // ===== 内部 =====

    private static boolean targetKeyRequired(String targetType) {
        return !"ALL".equals(targetType);
    }

    private QueryWrapper<Notice> visibleWrapper(String sub, String clientId) {
        QueryWrapper<Notice> qw = new QueryWrapper<>();
        boolean hasSub = sub != null && !sub.isBlank();
        boolean hasClient = clientId != null && !clientId.isBlank();
        qw.and(w -> {
            w.eq("target_type", "ALL");
            if (hasSub) {
                w.or(o -> o.eq("target_type", "USER").eq("target_key", sub));
                // 分组通知：读者账号在该组成员里才可见。客户端也走这条分支——它的 sub 来自登录令牌。
                w.or(o -> o.eq("target_type", "GROUP")
                        .apply("EXISTS (SELECT 1 FROM tbl_user_group g JOIN tbl_user_group_member m"
                                + " ON m.group_id = g.id WHERE g.group_code = tbl_notice.target_key"
                                + " AND m.sub = {0})", sub));
            }
            if (hasClient) {
                w.or(o -> o.eq("target_type", "CLIENT").eq("target_key", clientId));
            }
        });
        qw.and(w -> w.isNull("expire_time").or().gt("expire_time", LocalDateTime.now()));
        return qw;
    }

    /** 一条通知的已读构成：管控端账号数（人）+ 客户端台数（设备）。 */
    private record ReadCounts(long console, long client) {
        static final ReadCounts EMPTY = new ReadCounts(0, 0);

        long total() {
            return console + client;
        }
    }

    private Map<Long, ReadCounts> loadReadCounts(List<Notice> rows) {
        if (rows.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = rows.stream().map(Notice::getId).toList();
        Map<Long, ReadCounts> out = new HashMap<>();
        for (Map<String, Object> row : noticeMapper.countReads(ids)) {
            Object id = row.get("noticeId");
            if (id instanceof Number n) {
                out.put(n.longValue(), new ReadCounts(toLong(row.get("consoleCnt")), toLong(row.get("clientCnt"))));
            }
        }
        return out;
    }

    private static long toLong(Object value) {
        return value instanceof Number n ? n.longValue() : 0L;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /** 明细查询走 Map 结果集，JDBC 驱动可能给 Timestamp 也可能给 LocalDateTime，两种都收。 */
    private static LocalDateTime toTime(Object value) {
        if (value instanceof LocalDateTime time) {
            return time;
        }
        if (value instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime();
        }
        return null;
    }

    /**
     * 一条通知要推哪些频道、本来该覆盖多少账号与设备。
     *
     * @param channels 频道列表：ALL 一条、USER/CLIENT 一条、GROUP 是成员账号频道 + 成员设备频道
     * @param users    目标账号数（USER=1、GROUP=成员数、ALL=0 表示全员）
     * @param clients  目标设备数（CLIENT=1、GROUP=成员登录过的设备数）
     */
    private record Delivery(List<String> channels, int users, int clients) {
    }

    /**
     * 发布到 Centrifugo：ALL → {@code notices:all}，USER → {@code notices:u:<sub>}，
     * CLIENT → {@code notices:c:<clientId>}，GROUP → 组内每个成员的 {@code notices:u:<sub>}
     * 加上他们登录过的设备 {@code notices:c:<clientId>}（一人一账号频道 + 每台设备一路）。
     * 频道常量集中在 {@link CentrifugoService}，与签发 token 时的 channels claim 共用同一口径。
     */
    private Delivery deliveryOf(String targetType, String targetKey) {
        String key = targetKey == null ? "" : targetKey;
        switch (targetType == null ? "ALL" : targetType) {
            case "USER":
                return new Delivery(List.of(CentrifugoService.noticeUserChannel(key)), 1, 0);
            case "CLIENT":
                return new Delivery(List.of(CentrifugoService.noticeClientChannel(key)), 0, 1);
            case "GROUP":
                return groupDelivery(key);
            default:
                return new Delivery(List.of(CentrifugoService.NOTICE_ALL_CHANNEL), 0, 0);
        }
    }

    /**
     * 分组投递：成员账号频道 + 成员设备的客户端频道。
     * 组内没人、组里没人登录过客户端都属正常（只是没人收），不报错。
     */
    private Delivery groupDelivery(String groupCode) {
        List<String> subs = userGroupMemberMapper.listSubsByGroupCode(groupCode);
        if (subs == null || subs.isEmpty()) {
            log.debug("[Notice] 分组 {} 没有成员，通知只入库不推送", groupCode);
            return new Delivery(List.of(), 0, 0);
        }
        List<String> clientIds = clientSessionReportMapper.listClientIdsBySubs(subs);
        List<String> clients = clientIds == null ? List.of() : clientIds;
        List<String> channels = new ArrayList<>(subs.size() + clients.size());
        for (String sub : subs) {
            channels.add(CentrifugoService.noticeUserChannel(sub));
        }
        for (String clientId : clients) {
            channels.add(CentrifugoService.noticeClientChannel(clientId));
        }
        return new Delivery(channels, subs.size(), clients.size());
    }

    /** 推送失败只记 DEBUG：客户端还有轮询兜底，不能因为推不出去把发布搞失败。 */
    private void publish(Notice n, Delivery delivery) {
        if (delivery.channels().isEmpty()) {
            return;
        }
        try {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("type", "NOTICE");
            data.put("id", n.getId());
            data.put("title", n.getTitle());
            data.put("content", n.getContent());
            data.put("category", n.getCategory());
            data.put("level", n.getLevel());
            data.put("clientAction", n.getClientAction());
            data.put("bizType", n.getBizType());
            data.put("bizId", n.getBizId());
            data.put("linkPath", n.getLinkPath());
            data.put("createTime", n.getCreateTime() == null ? "" : n.getCreateTime().toString());
            for (String channel : delivery.channels()) {
                centrifugoService.publish(channel, data);
            }
            log.debug("[Notice] 已推送 id={} 频道 {} 个（账号 {}、设备 {}）",
                    n.getId(), delivery.channels().size(), delivery.users(), delivery.clients());
        } catch (Exception e) {
            log.debug("[Notice] 推送失败（客户端轮询兜底）id={} err={}", n.getId(), e.getMessage());
        }
    }

    private NoticeVO toVO(Notice n, Boolean read, ReadCounts counts) {
        NoticeVO vo = new NoticeVO();
        vo.setId(n.getId());
        vo.setTitle(n.getTitle());
        vo.setContent(n.getContent());
        vo.setCategory(n.getCategory());
        vo.setCategoryLabel(CATEGORY_LABELS.getOrDefault(n.getCategory(), n.getCategory()));
        vo.setLevel(n.getLevel());
        vo.setTargetType(n.getTargetType());
        vo.setTargetKey(n.getTargetKey());
        vo.setPushUserCount(n.getPushUserCount() == null ? 0 : n.getPushUserCount());
        vo.setPushClientCount(n.getPushClientCount() == null ? 0 : n.getPushClientCount());
        vo.setLinkPath(n.getLinkPath());
        vo.setClientAction(n.getClientAction());
        vo.setBizType(n.getBizType());
        vo.setBizId(n.getBizId());
        vo.setPublisherName(n.getPublisherName());
        vo.setCreateTime(n.getCreateTime());
        vo.setExpireTime(n.getExpireTime());
        vo.setRead(read);
        if (counts != null) {
            vo.setReadCount(counts.total());
            vo.setReadCountConsole(counts.console());
            vo.setReadCountClient(counts.client());
        }
        return vo;
    }

    private static String normalize(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
