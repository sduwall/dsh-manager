package com.dsh.manager.service.plugin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.common.DshVersionRange;
import com.dsh.manager.common.NpmPackageInspector;
import com.dsh.manager.domain.dto.AccessRule;
import com.dsh.manager.domain.dto.CatalogChangeEvent;
import com.dsh.manager.domain.dto.ClientAccessContext;
import com.dsh.manager.domain.dto.PluginInfoRequest;
import com.dsh.manager.domain.entity.CatalogEntity;
import com.dsh.manager.domain.entity.PluginPackage;
import com.dsh.manager.domain.vo.CatalogVO;
import com.dsh.manager.domain.vo.PluginVersionVO;
import com.dsh.manager.service.push.CentrifugoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 能力分发核心服务：本地落盘、registry 回源、目录（catalog）upsert、下载解析、信息更新与删除。
 *
 * <p>V23 起目录与包元数据按 capType 分表（PLUGIN 插件表 / SKILL+RECIPE 技能表），
 * 所有按 capCode 定位的操作都显式携带 capType，经 {@link CatalogStore}/{@link PackageStore} 路由。
 * 因此插件与技能可同名同版本而互不影响。落盘目录也已按 capType 分层。
 *
 * <p>客户端下载命中本地存储；仅当本地缺失才回源一次并缓存。并发缺包拉取按
 * (capType, capCode) 加锁，避免同名跨类型写竞争。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginService {

    private final PluginSettingService settingService;
    private final CatalogStore catalogStore;
    private final PackageStore packageStore;
    private final CentrifugoService centrifugoService;

    private final RestTemplate restTemplate = new RestTemplate();
    private final Map<String, Object> pullLocks = new ConcurrentHashMap<>();

    // ===================== 存储路径 =====================

    private Path storageRoot() {
        return Paths.get(settingService.getStoragePath());
    }

    private String sanitize(String s) {
        if (s == null || s.isEmpty()) {
            return "unknown";
        }
        return s.replaceAll("[^a-zA-Z0-9._@-]", "_");
    }

    private String normalizeCapType(String capType) {
        if (capType == null || capType.trim().isEmpty()) {
            return "PLUGIN";
        }
        return capType.trim().toUpperCase();
    }

    /** 落盘目录：{storage-path}/{capType}/{capCode}/{version}/。 */
    private Path packageDir(String capType, String capCode, String version) {
        return storageRoot().resolve(sanitize(normalizeCapType(capType)))
                .resolve(sanitize(capCode)).resolve(sanitize(version));
    }

    // ===================== 包元数据查询 =====================

    private PluginPackage findPackage(String capType, String capCode, String version) {
        QueryWrapper<PluginPackage> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode).eq("version", version);
        return packageStore.selectOne(capType, qw);
    }

    private PluginPackage findLatestPackage(String capType, String capCode) {
        QueryWrapper<PluginPackage> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode).orderByDesc("id").last("LIMIT 1");
        return packageStore.selectOne(capType, qw);
    }

    public boolean hasLocal(String capCode, String version) {
        return hasLocal("PLUGIN", capCode, version);
    }

    public boolean hasLocal(String capType, String capCode, String version) {
        PluginPackage p = findPackage(capType, capCode, version);
        return p != null && Files.exists(Paths.get(p.getStoragePath()));
    }

    // ===================== 上传落盘 =====================

    /** 兼容旧调用：默认按插件表处理。 */
    public PluginPackage storeUpload(String capCode, String version, String originalFileName,
                                     InputStream in, long size) throws IOException {
        return storeUpload(capCode, version, originalFileName, in, size, null);
    }

    /** 保存上传流到本地并 upsert 包元数据；同 (capType, capCode, version) 覆盖。 */
    public PluginPackage storeUpload(String capCode, String version, String originalFileName,
                                     InputStream in, long size, String capType) throws IOException {
        String type = normalizeCapType(capType);
        Path dir = packageDir(type, capCode, version);
        Files.createDirectories(dir);
        String fileName = sanitize(originalFileName);
        if (fileName.equals("unknown") || !fileName.endsWith(".tgz")) {
            fileName = sanitize(capCode) + "-" + sanitize(version) + ".tgz";
        }
        Path target = dir.resolve(fileName);

        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        long total;
        try (InputStream raw = in; OutputStream out = Files.newOutputStream(target)) {
            byte[] buf = new byte[8192];
            int n;
            total = 0;
            while ((n = raw.read(buf)) > 0) {
                md.update(buf, 0, n);
                out.write(buf, 0, n);
                total += n;
            }
        }
        String checksum = toHex(md.digest());

        PluginPackage pkg = findPackage(type, capCode, version);
        boolean insert = pkg == null;
        if (insert) {
            pkg = new PluginPackage();
        }
        LocalDateTime now = LocalDateTime.now();
        pkg.setCapCode(capCode);
        pkg.setVersion(version);
        pkg.setFileName(target.getFileName().toString());
        pkg.setStoragePath(target.toString());
        pkg.setSizeBytes(total);
        pkg.setChecksum(checksum);
        pkg.setSourceType("upload");
        pkg.setUpdateTime(now);
        if (insert) {
            pkg.setCreateTime(now);
            packageStore.insert(type, pkg);
        } else {
            packageStore.updateById(type, pkg);
        }
        log.info("[Plugin] 上传落盘 capType={} capCode={} version={} size={} path={}", type, capCode, version, total, target);
        return pkg;
    }

    // ===================== 目录（catalog）upsert =====================

    /** 兼容旧调用：默认插件表，不带工作台引用标识。 */
    public void upsertCatalogForServer(String capCode, String version, String name, String description,
                                       String author, String capType, String tags, String cover) {
        upsertCatalogForServer(capCode, version, name, description, author, capType, tags, cover, null, null);
    }

    /** 兼容旧调用：不带访问条件。 */
    public void upsertCatalogForServer(String capCode, String version, String name, String description,
                                       String author, String capType, String tags, String cover, String entryId) {
        upsertCatalogForServer(capCode, version, name, description, author, capType, tags, cover, entryId, null);
    }

    /** 确保存在一个 install_method='server' 的目录项（上传/拉取后调用）。空字段不覆盖现有值。 */
    public void upsertCatalogForServer(String capCode, String version, String name, String description,
                                       String author, String capType, String tags, String cover, String entryId,
                                       String accessRule) {
        String type = normalizeCapType(capType);
        QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode);
        CatalogEntity e = catalogStore.selectOne(type, qw);
        boolean insert = e == null;
        if (insert) {
            e = new CatalogEntity();
            e.setCapCode(capCode);
            e.setStatus(1);
            // name 无 DEFAULT 且 NOT NULL；MyBatis-Plus 跳过 null 字段会让严格模式报错，
            // 故给所有展示字段非空初值，再用调用方非空值覆盖。
            e.setName(capCode);
            e.setCapType(type);
            e.setDescription("");
            e.setAuthor("");
            e.setDownloadUrl("");
            e.setTags("");
            e.setCover("");
            e.setAccessRule("");
        }
        if (name != null) e.setName(name);
        if (description != null) e.setDescription(description);
        if (author != null) e.setAuthor(author);
        if (capType != null) e.setCapType(type);
        // entryId：空字符串视为「显式清空」，null 表示不改动（兼容旧调用）。
        if (entryId != null) e.setEntryId(entryId.trim());
        // accessRule：空字符串视为「显式清空（不限制）」，null 表示不改动。
        if (accessRule != null) e.setAccessRule(accessRule);
        if (tags != null) e.setTags(tags);
        if (cover != null) e.setCover(cover);
        e.setVersion(version);
        e.setInstallMethod("server");
        e.setInstallSpec("");
        e.setUpdateTime(LocalDateTime.now());
        if (insert) {
            e.setCreateTime(LocalDateTime.now());
            catalogStore.insert(type, e);
        } else {
            catalogStore.updateById(type, e);
        }
        publish(CatalogChangeEvent.UPDATED, e.getCapCode(), e.getCapType(), e.getVersion(), e.getStatus());
    }

    // ===================== dsh 版本区间自动解析 =====================

    /**
     * 按本地已落盘的 tarball 解析该插件/技能要求的 dsh 运行时区间，并回写目录。
     *
     * <p>只解析已缓存/已上传的包，不回源：管理端「拉取」「上传」都在本地留了 tgz，
     * 此时解析零网络成本；目录里人工填过非 `*` 的值时不覆盖。
     *
     * @return 解析出的区间；本地无包或 package.json 读不出时返回 {@code null}
     */
    public String deriveRangeFromLocal(String capType, String capCode, String version) {
        String type = normalizeCapType(capType);
        PluginPackage p = findPackage(type, capCode, version);
        if (p == null || p.getStoragePath() == null) {
            return null;
        }
        Path path = Paths.get(p.getStoragePath());
        if (!Files.exists(path)) {
            return null;
        }
        String range;
        try {
            range = NpmPackageInspector.deriveDshRange(Files.readAllBytes(path));
        } catch (IOException e) {
            log.warn("[Plugin] 解析 dsh 版本区间失败 capType={} capCode={} version={}: {}", type, capCode, version, e.getMessage());
            return null;
        }
        if (range == null) {
            return null;
        }
        fillCatalogRange(type, capCode, range);
        return range;
    }

    /** 目录里的区间还是空/`*` 时写入推导值；人工填写的保留。 */
    private void fillCatalogRange(String type, String capCode, String range) {
        QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode);
        CatalogEntity e = catalogStore.selectOne(type, qw);
        if (e == null) {
            return;
        }
        String cur = e.getDshVersionRange();
        boolean blank = cur == null || cur.trim().isEmpty() || DshVersionRange.parseLenient(cur).isAny();
        if (!blank) {
            return;
        }
        e.setDshVersionRange(range);
        e.setUpdateTime(LocalDateTime.now());
        catalogStore.updateById(type, e);
    }

    // ===================== 回源拉取（npm registry 风格） =====================

    /**
     * npm registry 风格的 tarball 地址拼接。
     * scoped 包路径段用 %2f 编码，文件名段只取裸包名（实测 registry 要求）。
     */
    private String buildTarballUrl(String base, String pkg, String version) {
        String b = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        String pathPart;
        String filePart;
        if (pkg.startsWith("@") && pkg.contains("/")) {
            int slash = pkg.indexOf('/');
            String scope = pkg.substring(0, slash);
            String bare = pkg.substring(slash + 1);
            pathPart = scope + "%2f" + bare;
            filePart = bare;
        } else {
            pathPart = pkg;
            filePart = pkg;
        }
        return b + "/" + pathPart + "/-/" + filePart + "-" + version + ".tgz";
    }

    /** 兼容旧调用：默认插件表。 */
    public Path pullFromRegistry(String capCode, String version, String pkg, String sourceUrl) throws IOException {
        return pullFromRegistry(capCode, version, pkg, sourceUrl, null, null);
    }

    /** 从 registry 拉取 tarball 并落盘缓存（按 capType+capCode 加锁）。 */
    public Path pullFromRegistry(String capCode, String version, String pkg, String sourceUrl,
                                 String capType, String entryId) throws IOException {
        String type = normalizeCapType(capType);
        String name = (pkg != null && !pkg.isEmpty()) ? pkg : capCode;
        String url = (sourceUrl != null && !sourceUrl.isEmpty())
                ? sourceUrl : buildTarballUrl(settingService.getSourceBaseUrl(), name, version);
        Object lock = pullLocks.computeIfAbsent(type + ":" + capCode, k -> new Object());
        synchronized (lock) {
            PluginPackage existing = findPackage(type, capCode, version);
            if (existing != null && Files.exists(Paths.get(existing.getStoragePath()))) {
                upsertCatalogForServer(capCode, version, null, null, null, type, null, null, entryId);
                return Paths.get(existing.getStoragePath());
            }
            byte[] bytes;
            try {
                bytes = restTemplate.getForObject(url, byte[].class);
            } catch (Exception e) {
                throw new IOException("从源拉取失败: " + url + " (" + e.getMessage() + ")");
            }
            if (bytes == null || bytes.length == 0) {
                throw new IOException("从源拉取为空: " + url);
            }
            Path dir = packageDir(type, capCode, version);
            Files.createDirectories(dir);
            String fileName = sanitize(name) + "-" + sanitize(version) + ".tgz";
            Path target = dir.resolve(fileName);
            Files.write(target, bytes);
            String checksum = toHex(sha256(bytes));

            boolean insert = existing == null;
            if (insert) {
                existing = new PluginPackage();
            }
            LocalDateTime now = LocalDateTime.now();
            existing.setCapCode(capCode);
            existing.setVersion(version);
            existing.setFileName(target.getFileName().toString());
            existing.setStoragePath(target.toString());
            existing.setSizeBytes((long) bytes.length);
            existing.setChecksum(checksum);
            existing.setSourceType("mirror");
            existing.setUpdateTime(now);
            if (insert) {
                existing.setCreateTime(now);
                packageStore.insert(type, existing);
            } else {
                packageStore.updateById(type, existing);
            }
            upsertCatalogForServer(capCode, version, null, null, null, type, null, null, entryId);
            // 包已经在本地：顺手从 package.json 把它的 dsh 版本要求解析出来填进目录。
            deriveRangeFromLocal(type, capCode, version);
            log.info("[Plugin] 回源缓存 capType={} capCode={} version={} bytes={} url={}", type, capCode, version, bytes.length, url);
            return target;
        }
    }

    /** 本地优先；缺失则回源。 */
    public Path ensurePackage(String capType, String capCode, String version, String pkg) throws IOException {
        PluginPackage p = findPackage(capType, capCode, version);
        if (p != null && Files.exists(Paths.get(p.getStoragePath()))) {
            return Paths.get(p.getStoragePath());
        }
        return pullFromRegistry(capCode, version, pkg, null, capType, null);
    }

    /**
     * 访问准入判定（V24 + 用户组/角色）：读取目录条目的 access_rule，按「客户端上报维度 +
     * 登录身份（sub / 用户名 / 用户组 / 角色）」匹配。规则为空 / 目录条目不存在 → 允许
     * （兼容历史数据与回源拉取场景，即默认不限制）。
     */
    public boolean isAccessAllowed(String capType, String capCode, ClientAccessContext ctx) {
        String type = normalizeCapType(capType);
        QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode);
        CatalogEntity e = catalogStore.selectOne(type, qw);
        if (e == null) {
            return true;
        }
        return AccessRule.parse(e.getAccessRule()).matches(ctx);
    }

    /** 下载解析：version 为空时取最新版本；本地缺失自动回源。 */
    public Path resolveForDownload(String capType, String capCode, String version) throws IOException {
        String ver = version;
        if (ver == null || ver.isEmpty()) {
            PluginPackage latest = findLatestPackage(capType, capCode);
            if (latest == null) {
                throw new IOException("未找到可用版本: " + capCode);
            }
            ver = latest.getVersion();
        }
        return ensurePackage(capType, capCode, ver, capCode);
    }

    private byte[] sha256(byte[] data) throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("计算校验和失败", e);
        }
    }

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private static String toHex(byte[] data) {
        char[] out = new char[data.length * 2];
        for (int i = 0; i < data.length; i++) {
            int v = data[i] & 0xFF;
            out[i * 2] = HEX[v >>> 4];
            out[i * 2 + 1] = HEX[v & 0x0F];
        }
        return new String(out);
    }

    // ===================== 目录管理（管理端） =====================

    /** 兼容旧调用：不带能力类型过滤（插件表）。 */
    public List<CatalogVO> listCatalog(String method, String keyword) {
        return listCatalog(method, keyword, "PLUGIN");
    }

    /** 管理列表：按 capType 选表（PLUGIN 插件表，SKILL/RECIPE 技能表），全状态。 */
    public List<CatalogVO> listCatalog(String method, String keyword, String capType) {
        String type = normalizeCapType(capType);
        QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
        if (method != null && !method.isEmpty()) {
            qw.eq("install_method", method);
        }
        if (keyword != null && !keyword.isEmpty()) {
            qw.and(w -> w.like("name", keyword).or().like("cap_code", keyword));
        }
        qw.orderByDesc("update_time");
        return catalogStore.selectList(type, qw).stream().map(CatalogVO::from).collect(Collectors.toList());
    }

    /** 按 capType 选表查询目录条目（引用关系检查 / 删除前置校验使用）；不存在返回 null。 */
    public CatalogVO findCatalog(String capType, Long id) {
        if (id == null) {
            return null;
        }
        String type = normalizeCapType(capType);
        return CatalogVO.from(catalogStore.selectById(type, id));
    }

    /** 列出某能力码下所有已落盘版本（按 capType 选表）。 */    public List<PluginVersionVO> listVersions(String capType, String capCode) {
        String type = normalizeCapType(capType);
        QueryWrapper<PluginPackage> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode).orderByDesc("id");
        List<PluginPackage> pkgs = packageStore.selectList(type, qw);
        QueryWrapper<CatalogEntity> cq = new QueryWrapper<>();
        cq.eq("cap_code", capCode);
        CatalogEntity catalog = catalogStore.selectOne(type, cq);
        String activeVersion = catalog == null ? null : catalog.getVersion();
        return pkgs.stream()
                .map(p -> PluginVersionVO.from(p, p.getVersion() != null && p.getVersion().equals(activeVersion)))
                .collect(Collectors.toList());
    }

    /** 把已存储的某个版本设为当前上架版本（按 capType 选表）。 */
    public void switchActiveVersion(String capType, String capCode, String version) {
        String type = normalizeCapType(capType);
        PluginPackage pkg = findPackage(type, capCode, version);
        if (pkg == null || !Files.exists(Paths.get(pkg.getStoragePath()))) {
            throw new IllegalArgumentException("未找到已存储的包: " + capCode + "@" + version);
        }
        QueryWrapper<CatalogEntity> cq = new QueryWrapper<>();
        cq.eq("cap_code", capCode);
        CatalogEntity e = catalogStore.selectOne(type, cq);
        if (e == null) {
            upsertCatalogForServer(capCode, version, null, null, null, type, null, null);
            return;
        }
        e.setVersion(version);
        if (!"server".equals(e.getInstallMethod())) {
            e.setInstallMethod("server");
            e.setInstallSpec("");
        }
        e.setUpdateTime(LocalDateTime.now());
        catalogStore.updateById(type, e);
        publish(CatalogChangeEvent.UPDATED, e.getCapCode(), e.getCapType(), e.getVersion(), e.getStatus());
    }

    /** 更新目录元数据（按 capType 选表，仅覆盖非空字段）。 */
    public void updateCatalogInfo(PluginInfoRequest req) {
        String type = normalizeCapType(req.getCapType());
        CatalogEntity e = null;
        if (req.getId() != null) {
            e = catalogStore.selectById(type, req.getId());
        } else if (req.getCapCode() != null && req.getVersion() != null) {
            QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
            qw.eq("cap_code", req.getCapCode()).eq("version", req.getVersion());
            e = catalogStore.selectOne(type, qw);
        }
        if (e == null) {
            throw new IllegalArgumentException("未找到对应目录条目（请提供 id 或 capCode+version，并携带 capType）");
        }
        // 选定表后类型已由 capType 决定；若实体现存类型与之不符，拒绝（防跨类型误写）。
        if (e.getCapType() != null && !type.equalsIgnoreCase(e.getCapType())) {
            throw new IllegalArgumentException("能力码 " + e.getCapCode() + " 在" + e.getCapType()
                    + "表中属于 " + e.getCapType() + "，与请求类型 " + type + " 不符");
        }
        Integer oldStatus = e.getStatus();
        if (req.getName() != null) e.setName(req.getName());
        if (req.getDescription() != null) e.setDescription(req.getDescription());
        if (req.getAuthor() != null) e.setAuthor(req.getAuthor());
        if (req.getEntryId() != null) e.setEntryId(req.getEntryId().trim());
        e.setCapType(type);
        if (req.getTags() != null) e.setTags(req.getTags());
        if (req.getCover() != null) e.setCover(req.getCover());
        // accessRule：空串=清除条件（不限制），null=不改动。
        if (req.getAccessRule() != null) e.setAccessRule(req.getAccessRule());
        if (req.getDownloadUrl() != null) e.setDownloadUrl(req.getDownloadUrl());
        if (req.getInstallSpec() != null) e.setInstallSpec(req.getInstallSpec());
        if (req.getInstallMethod() != null) e.setInstallMethod(req.getInstallMethod());
        if (req.getStatus() != null) e.setStatus(req.getStatus());
        if (req.getVersion() != null) e.setVersion(req.getVersion());
        // 版本区间：null=不改动，空串=清除（存 *），非法表达式按参数错误拒绝。
        if (req.getDshVersionRange() != null) {
            String text = req.getDshVersionRange().trim();
            try {
                e.setDshVersionRange(com.dsh.manager.common.DshVersionRange.parse(text).toString());
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException(
                        "dsh 版本区间不合法：" + text + "（" + ex.getMessage() + "）");
            }
        }
        e.setUpdateTime(LocalDateTime.now());
        catalogStore.updateById(type, e);
        boolean offline = Integer.valueOf(1).equals(oldStatus) && Integer.valueOf(0).equals(e.getStatus());
        publish(offline ? CatalogChangeEvent.OFFLINE : CatalogChangeEvent.UPDATED,
                e.getCapCode(), e.getCapType(), e.getVersion(), e.getStatus());
    }

    /** 删除目录条目及其所有版本包（按 capType 选表）。 */
    public void deleteCatalog(String capType, Long id) {
        String type = normalizeCapType(capType);
        CatalogEntity e = catalogStore.selectById(type, id);
        if (e == null) {
            throw new IllegalArgumentException("未找到目录条目 id=" + id);
        }
        String capCode = e.getCapCode();
        QueryWrapper<PluginPackage> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode);
        List<PluginPackage> pkgs = packageStore.selectList(type, qw);
        List<String> failed = new ArrayList<>();
        for (PluginPackage p : pkgs) {
            try {
                Files.deleteIfExists(Paths.get(p.getStoragePath()));
            } catch (IOException ex) {
                failed.add(p.getStoragePath());
            }
        }
        if (!pkgs.isEmpty()) {
            packageStore.delete(type, qw);
        }
        catalogStore.deleteById(type, id);
        publish(CatalogChangeEvent.OFFLINE, e.getCapCode(), e.getCapType(), e.getVersion(), 0);
        if (!failed.isEmpty()) {
            log.warn("[Plugin] 删除目录 {} 时部分文件清理失败: {}", capCode, failed);
        }
    }

    /** 目录发生任何写操作后通知在线客户端；具体刷新由客户端拉全量目录完成。 */
    private void publish(String eventType, String capCode, String capType, String version, Integer status) {
        centrifugoService.publishCatalogChange(CatalogChangeEvent.builder()
                .eventType(eventType)
                .capCode(capCode)
                .capType(capType)
                .version(version)
                .status(status)
                .eventTime(System.currentTimeMillis())
                .build());
    }
}
