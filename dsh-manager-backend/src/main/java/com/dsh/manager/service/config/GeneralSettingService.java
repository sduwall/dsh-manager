package com.dsh.manager.service.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.dsh.manager.config.GeneralSettingProperties;
import com.dsh.manager.domain.entity.DictHis;
import com.dsh.manager.domain.entity.DictItem;
import com.dsh.manager.domain.entity.DictVersion;
import com.dsh.manager.domain.vo.BlockMetaVO;
import com.dsh.manager.domain.vo.DictBlockVO;
import com.dsh.manager.domain.vo.DictChangeVO;
import com.dsh.manager.repository.DictHisMapper;
import com.dsh.manager.repository.DictMapper;
import com.dsh.manager.repository.DictVersionMapper;
import com.dsh.manager.service.auth.AuthPermitPaths;
import com.dsh.manager.service.feedback.FeedbackAttachmentSettings;
import com.dsh.manager.service.push.CentrifugoSettings;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import com.dsh.manager.domain.dto.PageSizePolicy;

import java.io.File;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * 管控端「通用配置」：面向配置量与请求量规模化设计。
 *
 * <p>权威源始终是 MySQL：{@code tbl_dict} 存配置值，{@code tbl_dict_version} 存单行版本号，
 * {@code tbl_dict_his} 存行级变更历史（旧值/新值），同时也是增量同步的变更清单与回滚依据。
 * tbl_dict 的 11 列结构保持不变，版本号与历史全部外置。
 *
 * <p><b>读路径</b>：进程内不可变快照，{@code getSettings()} 直接返回快照 Map（零分配、O(1)）；
 * 支持按 key / 按块查询，接口带 ETag 条件请求，客户端版本未变时零响应体。
 *
 * <p><b>写路径</b>：只 UPDATE 值真正变化的行（O(变更数)，不再 O(M²)+全量 UPDATE），
 * 同一事务内自增版本并写 tbl_dict_his，提交后刷新本节点、写 Redis 只读副本、广播版本号。
 *
 * <p><b>集群同步</b>（DB 唯一权威源，Redis 全程可选）：
 * <ol>
 *   <li>广播唤醒：Pub/Sub 只发版本号，订阅方加随机抖动后按版本拉增量，消除惊群；</li>
 *   <li>高频版本探测：只读 tbl_dict_version 一行，落后才查 tbl_dict_his 的增量段并按 key 批量回源；</li>
 *   <li>低频全量校对：修正任何增量遗漏（历史被清理 / 节点长期离线 / 版本被重置）；</li>
 *   <li>本地文件快照：DB 与 Redis 都不可用时降级启动；Redis 带版本只读快照用于冷启动卸载 DB。</li>
 * </ol>
 * 这里没有用 Redis Stream：tbl_dict_his 已经是可回溯的版本流水，Pub/Sub 只承担低延迟唤醒，
 * 避免同时维护两套可靠通道。这与 Apollo 用 ReleaseMessage 表当消息队列是同一思路。
 */
@Slf4j
@Service
public class GeneralSettingService {

    /** dict_value 为 varchar(100)，超长必须提前拦下，给出可读提示而不是让 MySQL 截断/报错。 */
    private static final int MAX_VALUE_LENGTH = 100;
    /** 密钥类配置对外展示的掩码；真实值只通过 getRawValue 提供给内部服务。 */
    private static final String SECRET_MASK = "********";
    private static final String UPDATE_USER = "system";
    private static final long VERSION_ROW_ID = 1L;
    private static final String OP_UPDATE = "UPDATE";
    private static final String OP_ROLLBACK = "ROLLBACK";
    private static final String OP_INSERT = "INSERT";
    /** 单次 IN 查询的 code 数量上限，避免 SQL 过长。 */
    private static final int IN_BATCH_SIZE = 500;

    /** 分页相关的两个配置项：候选档位清单、单页条数上限（PageQuery 读上限做校验）。 */
    private static final String PAGE_SIZE_KEY = "pageSize";
    private static final String MAX_PAGE_SIZE_KEY = "maxPageSize";
    /** 上限能设的最小值：比默认每页 10 还小就没法用了。 */
    private static final int MIN_MAX_PAGE_SIZE = 10;

    /** 表缺失 / 首次启动时的内置兜底值，保证前端始终能拿到一套完整配置。 */
    private static final Map<String, String> FALLBACK = Map.of(
            "platformName", "客户端管控台",
            "defaultHome", "/online",
            "pageSize", "10,20,50,100",
            "maxPageSize", "100",
            "refreshInterval", "30",
            "themeHue", "210",
            "showReleaseDot", "true");

    private final DictMapper dictMapper;
    private final DictVersionMapper versionMapper;
    private final DictHisMapper hisMapper;
    private final GeneralSettingProperties properties;
    private final GeneralSettingRedisSupport redis;
    private final TransactionTemplate txTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 单线程执行抖动刷新与本地快照落盘，不占用请求线程 / 调度线程。 */
    private final ScheduledExecutorService workers = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "general-setting-refresh");
        t.setDaemon(true);
        return t;
    });

    /** 只读快照整体替换，读路径无锁；刷新异常时保留旧值，不影响在线服务。 */
    private volatile Snapshot snapshot = buildSnapshot(Collections.emptyList(), 0L);

    public GeneralSettingService(DictMapper dictMapper,
                                 DictVersionMapper versionMapper,
                                 DictHisMapper hisMapper,
                                 GeneralSettingProperties properties,
                                 GeneralSettingRedisSupport redis,
                                 PlatformTransactionManager txManager) {
        this.dictMapper = dictMapper;
        this.versionMapper = versionMapper;
        this.hisMapper = hisMapper;
        this.properties = properties;
        this.redis = redis;
        this.txTemplate = new TransactionTemplate(txManager);
    }

    @PostConstruct
    public void init() {
        // 1) 先恢复本地快照：DB / Redis 暂时不可用时管控台仍有一套完整配置
        Snapshot local = readLocalSnapshot();
        if (local != null) {
            snapshot = local;
            log.info("[GeneralSetting] 已从本地快照恢复 {} 项配置, version={}", local.values.size(), local.version);
        }
        // 2) Redis 带版本只读快照：版本与 DB 一致时直接采用，避免多节点冷启动同时全表扫 DB
        try {
            long dbVersion = readDbVersion();
            String cached = redis.readSnapshot(dbVersion);
            if (cached != null) {
                Snapshot fromRedis = parseSnapshotJson(cached, dbVersion);
                if (fromRedis != null) {
                    snapshot = fromRedis;
                    log.info("[GeneralSetting] 冷启动复用 Redis 只读快照, version={}", dbVersion);
                }
            }
        } catch (Exception e) {
            log.warn("[GeneralSetting] 读取冷启动快照失败(继续回源 DB), err={}", e.getMessage());
        }
        // 3) 最终以 DB 为准做一次全量校对
        refreshFull();
        // 4) 必需配置行缺行自愈（存量库没跑增量脚本时，管控台也要能看到、能改这一项）
        ensurePermitPathsSetting();
        ensureCentrifugoSettings();
        ensureFeedbackAttachmentSetting();
        ensureOidcTtlSettings();
    }

    /**
     * 启动自愈：{@code authPermitAllPaths} 是 AuthFilter 运行时唯一的放行清单来源，
     * 缺行会导致「通用配置」里看不到「鉴权与安全」块，且匿名注册被拦（零豁免）。
     *
     * <p>只在启动阶段检查一次：内存快照里已有该 key 就直接返回（O(1)、零 DB 调用）；
     * 缺行时用默认值幂等补种，并在同一事务里自增版本 + 写一条 INSERT 历史，
     * 让其它节点按版本增量同步时识别为结构性变更、立即全量校对，而不必等 10 分钟全量周期。
     * 已有行（含运营在管控端改过的值）一律不覆盖；DB 不可用时只告警，不影响服务启动。
     */
    private void ensurePermitPathsSetting() {
        if (seedMissing(AuthPermitPaths.SETTING_KEY, AuthPermitPaths.DEFAULT_VALUE,
                AuthPermitPaths.SETTING_BLOCK)) {
            refreshFull();
            redis.publishVersion(snapshot.version);
            log.info("[GeneralSetting] 已自动补齐鉴权放行配置行（默认值 {}）, version={}",
                    AuthPermitPaths.DEFAULT_VALUE, snapshot.version);
        }
    }

    /**
     * Centrifugo 密钥轮换配置缺行自愈：初始值为空，运行时由 CentrifugoCredentialService
     * 回退到环境变量；管控端填入新值后无需重启即可切换。已有值一律不覆盖。
     */
    private void ensureCentrifugoSettings() {
        boolean inserted = false;
        inserted |= seedMissing(CentrifugoSettings.API_KEY, "", CentrifugoSettings.BLOCK);
        inserted |= seedMissing(CentrifugoSettings.HMAC_SECRET, "", CentrifugoSettings.BLOCK);
        inserted |= seedMissing(CentrifugoSettings.HMAC_PREVIOUS_SECRET, "", CentrifugoSettings.BLOCK);
        inserted |= seedMissing(CentrifugoSettings.HMAC_PREVIOUS_VALID_UNTIL, "", CentrifugoSettings.BLOCK);
        if (inserted) {
            refreshFull();
            redis.publishVersion(snapshot.version);
            log.info("[GeneralSetting] 已自动补齐实时推送密钥配置项, version={}", snapshot.version);
        }
    }

    /**
     * 反馈截图附件存储根目录缺行自愈：初始值为默认本地目录，
     * 运营在管控端改成共享存储绝对路径后无需重启即可生效。已有值一律不覆盖。
     */
    private void ensureFeedbackAttachmentSetting() {
        if (seedMissing(FeedbackAttachmentSettings.SETTING_KEY,
                FeedbackAttachmentSettings.DEFAULT_VALUE,
                FeedbackAttachmentSettings.BLOCK)) {
            refreshFull();
            redis.publishVersion(snapshot.version);
            log.info("[GeneralSetting] 已自动补齐反馈附件存储路径配置项, version={}", snapshot.version);
        }
    }

    /**
     * OIDC 令牌时长缺行自愈：IdP 运行时从 tbl_dict 读取，缺失/非法时回退 yml 默认；
     * 这里仍补种，保证控制台「鉴权与安全」块可见、可改。已有值（含运营改过的）不覆盖。
     */
    private void ensureOidcTtlSettings() {
        boolean inserted = false;
        for (OidcTtlSettings.Spec spec : OidcTtlSettings.ALL) {
            inserted |= seedMissing(spec.code(), spec.defaultValue(), OidcTtlSettings.BLOCK);
        }
        if (inserted) {
            refreshFull();
            redis.publishVersion(snapshot.version);
            log.info("[GeneralSetting] 已自动补齐 OIDC 令牌时长配置项, version={}", snapshot.version);
        }
    }

    /** OIDC TTL 必须是允许范围内的整数秒，避免误填 0/负数/超大值导致无法登录或令牌长期有效。 */
    private void validateOidcTtlValue(String code, String value) {
        OidcTtlSettings.Spec spec = OidcTtlSettings.byCode(code);
        if (spec == null) {
            return;
        }
        long seconds;
        try {
            seconds = Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(code + " 必须是整数秒");
        }
        if (seconds < spec.min() || seconds > spec.max()) {
            throw new IllegalArgumentException(code + " 取值需在 " + spec.min() + "~" + spec.max() + " 秒之间");
        }
    }

    /** 幂等补种单行配置：只有真的插入才 +1 版本并写 INSERT 历史；调用方负责刷新与广播。 */
    private boolean seedMissing(String code, String value, String block) {
        if (snapshot.byCode.containsKey(code)) {
            return false;
        }
        try {
            Boolean inserted = txTemplate.execute(status -> {
                int rows = dictMapper.insertIfAbsent(code, value, block);
                if (rows == 0) {
                    return false;
                }
                versionMapper.incrementVersion();
                Long allocated = versionMapper.lastVersion();
                long version = (allocated == null || allocated <= 0) ? readDbVersion() : allocated;
                DictItem row = dictMapper.selectOne(new LambdaQueryWrapper<DictItem>()
                        .eq(DictItem::getDictTypeCode, code)
                        .eq(DictItem::getDeleted, 0)
                        .orderByDesc(DictItem::getId).last("LIMIT 1"));
                DictHis his = new DictHis();
                his.setVersion(version);
                his.setDictId(row == null ? null : row.getId());
                his.setDictTypeCode(code);
                his.setDictTypeName(block);
                his.setNewValue(value);
                his.setOperation(OP_INSERT);
                his.setUptUsr(UPDATE_USER);
                his.setCreateTime(LocalDateTime.now());
                hisMapper.insert(his);
                return true;
            });
            return Boolean.TRUE.equals(inserted);
        } catch (Exception e) {
            log.warn("[GeneralSetting] 自动补齐配置失败 code={} (可手工执行增量 SQL), err={}",
                    code, e.getMessage());
            return false;
        }
    }

    @PreDestroy
    public void shutdown() {
        workers.shutdownNow();
    }

    // ------------------------------------------------------------------ 读路径

    /** 扁平全量值：密钥项脱敏后返回；内部消费真实值请用 getRawValue。 */
    public Map<String, String> getSettings() {
        Map<String, String> out = new LinkedHashMap<>(snapshot.values.size());
        for (Map.Entry<String, String> e : snapshot.values.entrySet()) {
            out.put(e.getKey(), maskIfSecret(e.getKey(), e.getValue()));
        }
        return Collections.unmodifiableMap(out);
    }

    /** 按需读取：只返回请求的配置项，密钥项同样脱敏。 */
    public Map<String, String> getSettings(Collection<String> keys) {
        Map<String, String> current = snapshot.values;
        Map<String, String> out = new LinkedHashMap<>();
        for (String key : keys) {
            String v = current.get(key);
            if (v != null) {
                out.put(key, maskIfSecret(key, v));
            }
        }
        return out;
    }

    /** 对外读取；密钥项返回掩码，避免接口/历史把真实凭据带出去。 */
    public String getValue(String key) {
        return maskIfSecret(key, snapshot.values.get(key));
    }

    /** 内部读取真实值，仅给签发/发布/配置写入等服务端组件使用。 */
    public String getRawValue(String key) {
        return snapshot.values.get(key);
    }

    private static String maskIfSecret(String key, String value) {
        return CentrifugoSettings.SECRET_KEYS.contains(key) && StringUtils.hasText(value)
                ? SECRET_MASK : value;
    }

    public List<DictBlockVO> getBlocks(String type, String keyword) {
        return getBlocks(type, keyword, Collections.emptyList());
    }

    /**
     * 分组块查询：配置量大时前端按块懒加载（type 指定单块），搜索时按 keyword 在内存快照里过滤。
     *
     * <p>中文搜索：控件显示名由前端 GENERAL_SCHEMA 内置（tbl_dict 保持 11 列、不落库），
     * 前端把「显示名命中」的 code 通过 extraCodes 传进来参与匹配；
     * 块名（dict_type_name）命中时返回整块，符合按「平台与导航」这类块名找配置的习惯。
     * 过滤结果重新构造 VO，不修改只读快照本身。
     */
    public List<DictBlockVO> getBlocks(String type, String keyword, Collection<String> extraCodes) {
        List<DictBlockVO> all = snapshot.blocks;
        boolean byType = StringUtils.hasText(type);
        boolean byKeyword = StringUtils.hasText(keyword);
        Set<String> extras = extraCodes == null || extraCodes.isEmpty()
                ? Collections.emptySet() : new HashSet<>(extraCodes);
        if (!byType && !byKeyword && extras.isEmpty()) {
            return all;
        }
        String kw = byKeyword ? keyword.trim().toLowerCase(java.util.Locale.ROOT) : "";
        List<DictBlockVO> out = new ArrayList<>();
        for (DictBlockVO block : all) {
            if (byType && !type.equals(block.getType())) {
                continue;
            }
            List<DictBlockVO.Item> items = block.getItems() == null ? List.of() : block.getItems();
            boolean blockNameHit = byKeyword
                    && (contains(block.getType(), kw) || contains(block.getTitle(), kw));
            if (!blockNameHit && (byKeyword || !extras.isEmpty())) {
                items = items.stream().filter(i ->
                        (byKeyword && (contains(i.getKey(), kw) || contains(i.getValue(), kw)))
                                || extras.contains(i.getKey())).toList();
                if (items.isEmpty()) {
                    continue;
                }
            }
            DictBlockVO copy = new DictBlockVO();
            copy.setType(block.getType());
            copy.setTitle(block.getTitle());
            copy.setSort(block.getSort());
            copy.setItems(items);
            out.add(copy);
        }
        return out;
    }

    private static boolean contains(String raw, String lowerKeyword) {
        return raw != null && raw.toLowerCase(java.util.Locale.ROOT).contains(lowerKeyword);
    }

    /** 块元数据：轻量清单，前端先拉它做折叠，展开某块才取具体配置。 */
    public List<BlockMetaVO> getBlockMeta() {
        List<BlockMetaVO> out = new ArrayList<>();
        for (DictBlockVO b : snapshot.blocks) {
            BlockMetaVO m = new BlockMetaVO();
            m.setType(b.getType());
            m.setTitle(b.getTitle());
            m.setSort(b.getSort());
            m.setCount(b.getItems() == null ? 0 : b.getItems().size());
            out.add(m);
        }
        return out;
    }

    public long currentVersion() {
        return snapshot.version;
    }

    /** 变更历史：可按配置项过滤，按 id 倒序，条数受上限保护。 */
    public List<DictChangeVO> listChanges(String code, Integer limit) {
        int max = properties.getMaxHistoryPageSize() == null ? 200 : properties.getMaxHistoryPageSize();
        int n = Math.min(Math.max(limit == null
                ? (properties.getDefaultHistoryPageSize() == null ? 50 : properties.getDefaultHistoryPageSize())
                : limit, 1), max);
        LambdaQueryWrapper<DictHis> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(code)) {
            w.eq(DictHis::getDictTypeCode, code);
        }
        w.orderByDesc(DictHis::getId).last("LIMIT " + n);
        return hisMapper.selectList(w).stream().map(this::toChangeVO).toList();
    }

    // ------------------------------------------------------------------ 写路径

    /**
     * 保存配置：兼容 PUT 全量与 PATCH 脏字段两种提交方式，内部都只写真正变化的行。
     * 无变化时不写库、不产生版本、不广播，直接返回当前值。
     */
    public Map<String, String> save(Map<String, String> req) {
        if (req == null || req.isEmpty()) {
            throw new IllegalArgumentException("配置内容为空");
        }
        Snapshot current = snapshot;
        Map<String, String> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : req.entrySet()) {
            String code = e.getKey();
            // 前端拿到的密钥是掩码；未修改就原样回传时视为「保持不变」，既不写库也不触发校验。
            if (CentrifugoSettings.SECRET_KEYS.contains(code) && SECRET_MASK.equals(e.getValue())) {
                continue;
            }
            if (!current.byCode.containsKey(code)) {
                throw new IllegalArgumentException("未知配置项: " + code);
            }
            String v = e.getValue() == null ? "" : e.getValue().trim();
            if (v.length() > MAX_VALUE_LENGTH) {
                throw new IllegalArgumentException(code + " 的配置值不能超过 " + MAX_VALUE_LENGTH
                        + " 个字符（dict_value varchar(100)）");
            }
            // 放行清单直接决定哪些接口免鉴权，落库前做格式校验，
            // 拦住 /** 这类会把全站接口裸奔的全局通配（校验规则见 AuthPermitPaths）。
            if (AuthPermitPaths.SETTING_KEY.equals(code)) {
                AuthPermitPaths.validate(v);
            }
            validateCentrifugoValue(code, v);
            validateFeedbackAttachmentDir(code, v);
            validatePageSizeValue(code, v);
            validateOidcTtlValue(code, v);
            if (PAGE_SIZE_KEY.equals(code)) {
                // 入库前规范化：按数值去重升序，避免「10,20,50,100,40」这种追加出来的乱序
                v = normalizePageSizeList(v);
            }
            normalized.put(code, v);
        }
        // 候选行数与最大每页条数联动校验：候选档位超过上限的话，用户一选就被 40001 拒
        validatePageSizeAgainstMax(current, normalized);

        List<Change> changes = new ArrayList<>();
        for (Map.Entry<String, String> e : normalized.entrySet()) {
            DictItem row = current.byCode.get(e.getKey());
            String old = row.getDictValue() == null ? "" : row.getDictValue();
            if (!old.equals(e.getValue())) {
                changes.add(new Change(row, old, e.getValue()));
            }
        }
        if (changes.isEmpty()) {
            return getSettings();
        }

        long version = commitAndVersion(changes, OP_UPDATE);
        afterCommit(version);
        log.info("[GeneralSetting] 保存 {} 项变更, version={}", changes.size(), version);
        return getSettings();
    }

    /** 密钥留空表示沿用启动环境变量；非空则强制最小长度，防止误设弱密钥。 */
    private static void validateCentrifugoValue(String code, String value) {
        if (CentrifugoSettings.SECRET_KEYS.contains(code) && StringUtils.hasText(value)
                && value.length() < 16) {
            throw new IllegalArgumentException(code + " 至少需要 16 个字符（建议 32 位随机串）");
        }
        if (CentrifugoSettings.HMAC_PREVIOUS_VALID_UNTIL.equals(code) && StringUtils.hasText(value)) {
            try {
                long until = Long.parseLong(value);
                if (until < 0) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(code + " 必须是 Unix 秒时间戳（非负整数）");
            }
        }
    }

    /**
     * 反馈附件存储根目录校验：只接受「单层相对路径」或「绝对路径」。
     *
     * <p>拒绝 {@code ../} 路径穿越片段——否则运营误配一次就可能把上传的附件
     * 写到后端进程工作目录之外的系统位置。校验只拦穿越与空片段，
     * 不限制绝对路径（多集群挂共享存储正是要用绝对路径）。
     */
    private static void validateFeedbackAttachmentDir(String code, String value) {
        if (!FeedbackAttachmentSettings.SETTING_KEY.equals(code)) {
            return;
        }
        if (!StringUtils.hasText(value)) {
            return;
        }
        String normalized = value.replace('\\', '/');
        if (normalized.contains("../") || normalized.endsWith("..")
                || normalized.startsWith("/../") || normalized.contains("/../")) {
            throw new IllegalArgumentException("附件存储路径不能包含 .. 路径穿越片段");
        }
        if (normalized.contains("//")) {
            throw new IllegalArgumentException("附件存储路径不能包含连续分隔符");
        }
    }

    /**
     * 规范化「每页候选行数」：按数值去重升序后重新拼接（如 10,20,50,100,40 → 10,20,40,50,100）。
     * 存进去的就是展示顺序，列表页下拉、变更历史、回滚都看到同一份顺好的清单。
     */
    /** 包内可见，便于单测直接验证规范化结果。 */
    static String normalizePageSizeList(String value) {
        TreeSet<Integer> nums = new TreeSet<>();
        for (String seg : value.split("[,，;；、\\s]+")) {
            if (seg.isEmpty()) {
                continue;
            }
            try {
                nums.add(Integer.parseInt(seg));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("每页候选行数含非法项: " + seg);
            }
        }
        if (nums.isEmpty()) {
            throw new IllegalArgumentException("每页候选行数至少要填一项，如 10,20,50,100");
        }
        return nums.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    /**
     * 「最大每页条数」校验：必须是 10~{@link PageSizePolicy#CEILING} 的整数。
     * 上限本身可改，但改大等于放开所有列表接口的单次返回量，页面侧还要求二次确认。
     */
    private static void validatePageSizeValue(String code, String value) {
        if (!MAX_PAGE_SIZE_KEY.equals(code)) {
            return;
        }
        int v;
        try {
            v = Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("最大每页条数必须是整数");
        }
        if (v < MIN_MAX_PAGE_SIZE || v > PageSizePolicy.CEILING) {
            throw new IllegalArgumentException("最大每页条数必须在 " + MIN_MAX_PAGE_SIZE
                    + "~" + PageSizePolicy.CEILING + " 之间");
        }
    }

    /**
     * 候选行数与最大每页条数联动：候选清单里不能有超过上限的值，
     * 否则用户在下拉里选中就被后端 40001 拒（报文里的上限也是新值）。
     * 只校验其中一个变更时，另一个取当前生效值。
     */
    private static void validatePageSizeAgainstMax(Snapshot current, Map<String, String> normalized) {
        String maxRaw = normalized.getOrDefault(MAX_PAGE_SIZE_KEY,
                current.values.getOrDefault(MAX_PAGE_SIZE_KEY, String.valueOf(PageSizePolicy.DEFAULT_MAX)));
        String listRaw = normalized.getOrDefault(PAGE_SIZE_KEY,
                current.values.getOrDefault(PAGE_SIZE_KEY, "10,20,50,100"));
        int max;
        try {
            max = Integer.parseInt(maxRaw.trim());
        } catch (NumberFormatException e) {
            max = PageSizePolicy.DEFAULT_MAX;
        }
        for (String seg : listRaw.split("[,，;；、\\s]+")) {
            if (seg.isEmpty()) {
                continue;
            }
            int n;
            try {
                n = Integer.parseInt(seg);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("每页候选行数含非法项: " + seg);
            }
            if (n < 1) {
                throw new IllegalArgumentException("每页候选行数含非法项: " + seg + "（必须 ≥ 1）");
            }
            if (n > max) {
                throw new IllegalArgumentException("每页候选行数里的 " + n
                        + " 超过最大每页条数 " + max + "，请先调大最大每页条数或去掉该档位");
            }
        }
    }

    /**
     * 撤销某一次保存：取该版本各行的 old_value 写回（历史只追加不删除），
     * 回滚本身产生一个新版本并记 ROLLBACK 记录，保证「所有变更历史」完整可追溯。
     */
    public Map<String, String> rollback(long targetVersion) {
        List<DictHis> records = hisMapper.selectList(new LambdaQueryWrapper<DictHis>()
                .eq(DictHis::getVersion, targetVersion)
                .orderByAsc(DictHis::getId));
        if (records.isEmpty()) {
            throw new IllegalArgumentException("版本 " + targetVersion + " 没有变更记录");
        }
        Snapshot current = snapshot;
        List<Change> changes = new ArrayList<>();
        for (DictHis h : records) {
            DictItem row = current.byCode.get(h.getDictTypeCode());
            if (row == null) {
                continue;
            }
            String target = h.getOldValue() == null ? "" : h.getOldValue();
            if (target.length() > MAX_VALUE_LENGTH) {
                continue;
            }
            String old = row.getDictValue() == null ? "" : row.getDictValue();
            if (!old.equals(target)) {
                changes.add(new Change(row, old, target));
            }
        }
        if (changes.isEmpty()) {
            return getSettings();
        }
        long version = commitAndVersion(changes, OP_ROLLBACK);
        afterCommit(version);
        log.info("[GeneralSetting] 回滚版本 {} 的 {} 项变更, 新 version={}", targetVersion, changes.size(), version);
        return getSettings();
    }

    /** 同一事务内：版本号原子 +1 → 更新变化行 → 写行级历史（旧值/新值）。 */
    private long commitAndVersion(List<Change> changes, String operation) {
        Long version = txTemplate.execute(status -> {
            versionMapper.incrementVersion();
            Long allocated = versionMapper.lastVersion();
            long v = (allocated == null || allocated <= 0) ? readDbVersion() : allocated;
            LocalDateTime now = LocalDateTime.now();
            for (Change c : changes) {
                DictItem update = new DictItem();
                update.setId(c.row.getId());
                update.setDictValue(c.newValue);
                update.setUpdateTime(now);
                update.setUptUsr(UPDATE_USER);
                dictMapper.updateById(update);

                DictHis his = new DictHis();
                his.setVersion(v);
                his.setDictId(c.row.getId());
                his.setDictTypeCode(c.row.getDictTypeCode());
                his.setDictTypeName(c.row.getDictTypeName());
                his.setOldValue(c.oldValue);
                his.setNewValue(c.newValue);
                his.setOperation(operation);
                his.setUptUsr(UPDATE_USER);
                his.setCreateTime(now);
                hisMapper.insert(his);
            }
            return v;
        });
        return version == null ? snapshot.version : version;
    }

    /** 事务提交后：本节点立即回源 → 写 Redis 只读副本 → 广播版本号。 */
    private void afterCommit(long version) {
        refreshFull();
        redis.writeSnapshot(version, snapshotJson(snapshot));
        redis.publishVersion(version);
    }

    // ------------------------------------------------------------------ 同步路径

    /** 全量重载：启动、管理端保存后、低频校对时使用。异常保留旧快照。 */
    public synchronized void refreshFull() {
        try {
            List<DictItem> loaded = dictMapper.selectList(new LambdaQueryWrapper<DictItem>()
                    .eq(DictItem::getDeleted, 0)
                    .orderByAsc(DictItem::getId));
            applySnapshot(buildSnapshot(loaded, readDbVersion()), false);
        } catch (Exception e) {
            log.warn("[GeneralSetting] 全量刷新失败(保留旧值), 若未建表请执行 external_docs/sql/tbl_dict.sql, err={}",
                    e.getMessage());
        }
    }

    /** 版本探测：只读单行版本号，落后才拉增量；版本回退时做全量校对。 */
    public synchronized void probeVersionAndApply() {
        try {
            long dbVersion = readDbVersion();
            long local = snapshot.version;
            if (dbVersion == local) {
                return;
            }
            if (dbVersion < local) {
                log.warn("[GeneralSetting] 检测到版本回退 {} -> {}, 触发全量校对", local, dbVersion);
                refreshFull();
                return;
            }
            applyIncremental(dbVersion);
        } catch (Exception e) {
            log.warn("[GeneralSetting] 版本探测失败(等待下一轮), err={}", e.getMessage());
        }
    }

    /**
     * 增量同步：查 tbl_dict_his 的增量段得到变更 code 集合，按 code 批量回查 tbl_dict。
     * 出现 INSERT / DELETE 等结构性变更，或增量段已被清理时，退化为全量校对。
     */
    private void applyIncremental(long targetVersion) {
        long local = snapshot.version;
        List<DictHis> delta = hisMapper.selectList(new LambdaQueryWrapper<DictHis>()
                .gt(DictHis::getVersion, local)
                .le(DictHis::getVersion, targetVersion)
                .orderByAsc(DictHis::getId));
        boolean structural = delta.stream().anyMatch(h ->
                !OP_UPDATE.equals(h.getOperation()) && !OP_ROLLBACK.equals(h.getOperation()));
        if (structural) {
            refreshFull();
            return;
        }
        Set<String> codes = new LinkedHashSet<>();
        for (DictHis h : delta) {
            if (h.getDictTypeCode() != null) {
                codes.add(h.getDictTypeCode());
            }
        }
        if (codes.isEmpty()) {
            // 版本已变却没有行级流水（手工 INSERT 新配置项、历史段被清理、版本号被手工 +1）：
            // 此时只更新版本号而保留旧内容会让节点「假同步」，必须全量校对才能拿到新行。
            // 新增 authPermitAllPaths 这类配置项时，靠这里保证其它节点也能即时收敛。
            refreshFull();
            return;
        }

        Map<Long, DictItem> merged = new LinkedHashMap<>(snapshot.byId);
        List<String> allCodes = new ArrayList<>(codes);
        for (int i = 0; i < allCodes.size(); i += IN_BATCH_SIZE) {
            List<String> part = allCodes.subList(i, Math.min(i + IN_BATCH_SIZE, allCodes.size()));
            // 不加 deleted 过滤：拿到被逻辑删除的行才能从内存快照中移除
            List<DictItem> rows = dictMapper.selectList(new LambdaQueryWrapper<DictItem>()
                    .in(DictItem::getDictTypeCode, part));
            for (DictItem row : rows) {
                if (!Integer.valueOf(1).equals(row.getDeleted())) {
                    merged.put(row.getId(), row);
                } else {
                    merged.remove(row.getId());
                }
            }
        }
        List<DictItem> ordered = new ArrayList<>(merged.values());
        ordered.sort(Comparator.comparing(DictItem::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        applySnapshot(buildSnapshot(ordered, targetVersion), false);
    }

    /** 收到广播后延迟一点点再回源，错开各节点，避免 DB 惊群。 */
    public void scheduleIncrementalApply(long hintVersion) {
        long jitter = properties.getApplyJitterMillis() == null ? 0L : properties.getApplyJitterMillis();
        long delay = jitter > 0 ? ThreadLocalRandom.current().nextLong(0, jitter + 1) : 0L;
        workers.schedule(this::probeVersionAndApply, delay, TimeUnit.MILLISECONDS);
        log.debug("[GeneralSetting] 收到版本 {} 的刷新广播, 延迟 {}ms 应用", hintVersion, delay);
    }

    @Scheduled(fixedDelayString = "#{@generalSettingProperties.versionProbeInterval.toMillis()}",
            initialDelayString = "5000")
    public void scheduledVersionProbe() {
        long jitter = properties.getProbeJitterMillis() == null ? 0L : properties.getProbeJitterMillis();
        long delay = jitter > 0 ? ThreadLocalRandom.current().nextLong(0, jitter + 1) : 0L;
        workers.schedule(this::probeVersionAndApply, delay, TimeUnit.MILLISECONDS);
    }

    @Scheduled(fixedDelayString = "#{@generalSettingProperties.fullSyncInterval.toMillis()}",
            initialDelayString = "#{@generalSettingProperties.fullSyncInterval.toMillis()}")
    public void scheduledFullSync() {
        refreshFull();
    }

    private long readDbVersion() {
        DictVersion row = versionMapper.selectById(VERSION_ROW_ID);
        return row == null || row.getVersion() == null ? 0L : row.getVersion();
    }

    /** 替换快照并异步落本地文件；Redis 副本只在管理端写入后刷新，避免每个节点重复写。 */
    private void applySnapshot(Snapshot next, boolean writeRedis) {
        snapshot = next;
        // 上限随配置一起生效：PageQuery 校验读的是这个静态值，换完快照所有接口立刻按新上限走
        PageSizePolicy.apply(next.values.get(MAX_PAGE_SIZE_KEY));
        writeLocalSnapshotAsync(next);
        if (writeRedis) {
            redis.writeSnapshot(next.version, snapshotJson(next));
        }
    }

    // ------------------------------------------------------------------ 本地文件快照

    private void writeLocalSnapshotAsync(Snapshot snap) {
        String json = snapshotJson(snap);
        workers.execute(() -> {
            try {
                Path path = Paths.get(properties.getSnapshotPath());
                Path parent = path.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
                Files.writeString(tmp, json, java.nio.charset.StandardCharsets.UTF_8);
                try {
                    Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (Exception e) {
                log.warn("[GeneralSetting] 写本地快照失败(仅影响降级启动), err={}", e.getMessage());
            }
        });
    }

    private Snapshot readLocalSnapshot() {
        try {
            File file = new File(properties.getSnapshotPath());
            if (!file.isFile()) {
                return null;
            }
            LocalSnapshot local = objectMapper.readValue(file, LocalSnapshot.class);
            if (local == null || local.getRows() == null) {
                return null;
            }
            List<DictItem> rows = new ArrayList<>();
            for (LocalRow lr : local.getRows()) {
                DictItem item = new DictItem();
                item.setId(lr.getId());
                item.setDictTypeCode(lr.getCode());
                item.setDictTypeName(lr.getName());
                item.setDictValue(lr.getValue());
                item.setDeleted(0);
                rows.add(item);
            }
            return buildSnapshot(rows, local.getVersion());
        } catch (Exception e) {
            log.warn("[GeneralSetting] 读本地快照失败(忽略), err={}", e.getMessage());
            return null;
        }
    }

    private String snapshotJson(Snapshot snap) {
        try {
            return objectMapper.writeValueAsString(toLocal(snap));
        } catch (Exception e) {
            return "{}";
        }
    }

    private Snapshot parseSnapshotJson(String json, long version) {
        try {
            LocalSnapshot local = objectMapper.readValue(json, LocalSnapshot.class);
            if (local == null || local.getRows() == null) {
                return null;
            }
            List<DictItem> rows = new ArrayList<>();
            for (LocalRow lr : local.getRows()) {
                DictItem item = new DictItem();
                item.setId(lr.getId());
                item.setDictTypeCode(lr.getCode());
                item.setDictTypeName(lr.getName());
                item.setDictValue(lr.getValue());
                item.setDeleted(0);
                rows.add(item);
            }
            return buildSnapshot(rows, version);
        } catch (Exception e) {
            return null;
        }
    }

    private static LocalSnapshot toLocal(Snapshot snap) {
        LocalSnapshot local = new LocalSnapshot();
        local.setVersion(snap.version);
        List<LocalRow> rows = new ArrayList<>();
        for (DictItem row : snap.byId.values()) {
            LocalRow lr = new LocalRow();
            lr.setId(row.getId());
            lr.setCode(row.getDictTypeCode());
            lr.setName(row.getDictTypeName());
            lr.setValue(row.getDictValue());
            rows.add(lr);
        }
        local.setRows(rows);
        return local;
    }

    // ------------------------------------------------------------------ 内部结构

    private static Snapshot buildSnapshot(List<DictItem> rows, long version) {
        Map<Long, DictItem> byId = new LinkedHashMap<>();
        Map<String, DictItem> byCode = new LinkedHashMap<>();
        Map<String, String> values = new LinkedHashMap<>(FALLBACK);
        Map<String, DictBlockVO> byName = new LinkedHashMap<>();

        for (DictItem row : rows) {
            byId.put(row.getId(), row);
            String code = row.getDictTypeCode();
            if (code == null) {
                continue;
            }
            byCode.put(code, row);
            values.put(code, row.getDictValue() == null ? "" : row.getDictValue());

            String name = StringUtils.hasText(row.getDictTypeName()) ? row.getDictTypeName() : "未分组";
            int nextSort = byName.size();
            DictBlockVO block = byName.computeIfAbsent(name, n -> {
                DictBlockVO b = new DictBlockVO();
                b.setType(n);
                b.setTitle(n);
                b.setSort(nextSort);
                b.setItems(new ArrayList<>());
                return b;
            });
            DictBlockVO.Item item = new DictBlockVO.Item();
            item.setId(row.getId());
            item.setKey(code);
            item.setValue(maskIfSecret(code, row.getDictValue() == null ? "" : row.getDictValue()));
            block.getItems().add(item);
        }
        return new Snapshot(
                Collections.unmodifiableMap(values),
                Collections.unmodifiableMap(byId),
                Collections.unmodifiableMap(byCode),
                Collections.unmodifiableList(new ArrayList<>(byName.values())),
                version);
    }

    private DictChangeVO toChangeVO(DictHis h) {
        DictChangeVO vo = new DictChangeVO();
        vo.setId(h.getId());
        vo.setVersion(h.getVersion());
        vo.setCode(h.getDictTypeCode());
        vo.setBlock(h.getDictTypeName());
        vo.setOldValue(maskIfSecret(h.getDictTypeCode(), h.getOldValue()));
        vo.setNewValue(maskIfSecret(h.getDictTypeCode(), h.getNewValue()));
        vo.setOperation(h.getOperation());
        vo.setOperator(h.getUptUsr());
        vo.setCreateTime(h.getCreateTime());
        return vo;
    }

    /** 不可变快照：读路径整体替换，无锁、零分配。 */
    private static final class Snapshot {
        final Map<String, String> values;
        final Map<Long, DictItem> byId;
        final Map<String, DictItem> byCode;
        final List<DictBlockVO> blocks;
        final long version;

        Snapshot(Map<String, String> values, Map<Long, DictItem> byId, Map<String, DictItem> byCode,
                 List<DictBlockVO> blocks, long version) {
            this.values = values;
            this.byId = byId;
            this.byCode = byCode;
            this.blocks = blocks;
            this.version = version;
        }
    }

    private record Change(DictItem row, String oldValue, String newValue) {
    }

    /** 本地文件 / Redis 只读快照的序列化结构（只含展示与增量所需字段，无 LocalDateTime）。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LocalSnapshot {
        private long version;
        private List<LocalRow> rows;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LocalRow {
        private Long id;
        private String code;
        private String name;
        private String value;
    }
}
