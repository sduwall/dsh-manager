package com.dsh.manager.service.plugin;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.CatalogChangeEvent;
import com.dsh.manager.domain.dto.PluginInfoRequest;
import com.dsh.manager.domain.entity.CatalogEntity;
import com.dsh.manager.domain.entity.PluginPackage;
import com.dsh.manager.domain.vo.CatalogVO;
import com.dsh.manager.domain.vo.PluginVersionVO;
import com.dsh.manager.repository.CatalogMapper;
import com.dsh.manager.repository.PluginPackageMapper;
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
 * 插件分发核心服务：本地落盘存储、从配置 registry 回源拉取/缓存、目录（catalog）upsert、
 * 下载解析（本地优先 + 缺包自动回源）、信息更新与删除。
 *
 * <p>客户端下载永远命中本地存储；仅当本地缺失时才回源（一次），回源后缓存，二次走本地。
 * 并发缺包拉取按 capCode+version 加锁，避免重复下载。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginService {

    private final PluginSettingService settingService;
    private final PluginPackageMapper packageMapper;
    private final CatalogMapper catalogMapper;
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

    // ===================== 包元数据查询 =====================

    private PluginPackage findPackage(String capCode, String version) {
        QueryWrapper<PluginPackage> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode).eq("version", version);
        return packageMapper.selectOne(qw);
    }

    private PluginPackage findLatestPackage(String capCode) {
        QueryWrapper<PluginPackage> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode).orderByDesc("id").last("LIMIT 1");
        return packageMapper.selectOne(qw);
    }

    public boolean hasLocal(String capCode, String version) {
        PluginPackage p = findPackage(capCode, version);
        return p != null && Files.exists(Paths.get(p.getStoragePath()));
    }

    // ===================== 上传落盘 =====================

    /** 保存上传流到本地并 upsert 包元数据；同 capCode+version 覆盖。返回包记录。 */
    public PluginPackage storeUpload(String capCode, String version, String originalFileName,
                                     InputStream in, long size) throws IOException {
        Path dir = storageRoot().resolve(sanitize(capCode)).resolve(sanitize(version));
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

        PluginPackage pkg = findPackage(capCode, version);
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
            packageMapper.insert(pkg);
        } else {
            packageMapper.updateById(pkg);
        }
        log.info("[Plugin] 上传落盘 capCode={} version={} size={} path={}", capCode, version, total, target);
        return pkg;
    }

    // ===================== 目录（catalog）upsert =====================

    /** 确保存在一个 install_method='server' 的目录项（上传/拉取后调用）。空字段不覆盖现有值。 */
    public void upsertCatalogForServer(String capCode, String version, String name, String description,
                                       String author, String capType, String tags, String cover) {
        QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode);
        CatalogEntity e = catalogMapper.selectOne(qw);
        boolean insert = e == null;
        if (insert) {
            e = new CatalogEntity();
            e.setCapCode(capCode);
            e.setStatus(1);
            // 新上架条目必须补齐 NOT NULL 且无默认值的列。tbl_plugin_catalog.name 没有 DEFAULT，
            // 而一键拉取 / 上传默认不传 name；MyBatis-Plus 默认跳过 null 字段，MySQL 严格模式下会抛
            // "Field 'name' doesn't have a default value" —— 结果是包已落盘、目录却没写进去，客户端看不到。
            // 这里给所有展示字段一个非空初值，后面再用调用方传入的非空值覆盖。
            e.setName(capCode);
            e.setCapType("PLUGIN");
            e.setDescription("");
            e.setAuthor("");
            e.setDownloadUrl("");
            e.setTags("");
            e.setCover("");
        }
        if (name != null) e.setName(name);
        if (description != null) e.setDescription(description);
        if (author != null) e.setAuthor(author);
        if (capType != null) e.setCapType(capType.toUpperCase());
        if (tags != null) e.setTags(tags);
        if (cover != null) e.setCover(cover);
        e.setVersion(version);
        e.setInstallMethod("server");
        e.setInstallSpec("");
        e.setUpdateTime(LocalDateTime.now());
        if (insert) {
            e.setCreateTime(LocalDateTime.now());
            catalogMapper.insert(e);
        } else {
            catalogMapper.updateById(e);
        }
        publish(CatalogChangeEvent.UPDATED, e.getCapCode(), e.getCapType(), e.getVersion(), e.getStatus());
    }

    // ===================== 回源拉取（npm registry 风格） =====================

    /**
     * npm registry 风格的 tarball 地址拼接。
     * <pre>
     *   普通包  lodash@4.17.21     -> {base}/lodash/-/lodash-4.17.21.tgz
     *   scoped  @scope/name@1.0.0  -> {base}/@scope%2fname/-/name-1.0.0.tgz
     * </pre>
     * 注意：scoped 包的<strong>文件名段只取裸包名</strong>，不带 {@code @scope/}；
     * 早期实现两段都用完整包名，实测 registry 返回 404（例如
     * {@code @sduwall/dsh-wall-mcp-manager/-/@sduwall%2fdsh-wall-mcp-manager-0.2.0.tgz}）。
     * 路径段用 {@code %2f} 编码，已实测 registry 同时接受 {@code /} 与 {@code %2f} 两种形式。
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

    /** 从 registry 拉取 tarball 并落盘缓存（已按 capCode+version 加锁，调用方需保证锁外已二次检查）。 */
    public Path pullFromRegistry(String capCode, String version, String pkg, String sourceUrl) throws IOException {
        String name = (pkg != null && !pkg.isEmpty()) ? pkg : capCode;
        String url = (sourceUrl != null && !sourceUrl.isEmpty())
                ? sourceUrl : buildTarballUrl(settingService.getSourceBaseUrl(), name, version);
        Object lock = pullLocks.computeIfAbsent(capCode + ":" + version, k -> new Object());
        synchronized (lock) {
            PluginPackage existing = findPackage(capCode, version);
            if (existing != null && Files.exists(Paths.get(existing.getStoragePath()))) {
                // 命中本地缓存同样要保证目录条目存在：历史数据可能「包已落盘但目录写入失败」，
                // 若这里直接 return，重复点「一键拉取」会一直走缓存、永远修不回市场可见性。
                upsertCatalogForServer(capCode, version, null, null, null, null, null, null);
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
            Path dir = storageRoot().resolve(sanitize(capCode)).resolve(sanitize(version));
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
                packageMapper.insert(existing);
            } else {
                packageMapper.updateById(existing);
            }
            upsertCatalogForServer(capCode, version, null, null, null, null, null, null);
            log.info("[Plugin] 回源缓存 capCode={} version={} bytes={} url={}", capCode, version, bytes.length, url);
            return target;
        }
    }

    /** 本地优先；缺失则回源（默认包名取 capCode）。 */
    public Path ensurePackage(String capCode, String version, String pkg) throws IOException {
        PluginPackage p = findPackage(capCode, version);
        if (p != null && Files.exists(Paths.get(p.getStoragePath()))) {
            return Paths.get(p.getStoragePath());
        }
        return pullFromRegistry(capCode, version, pkg, null);
    }

    /** 下载解析：version 为空时取最新版本；本地缺失自动回源。返回落盘文件路径。 */
    public Path resolveForDownload(String capCode, String version) throws IOException {
        String ver = version;
        if (ver == null || ver.isEmpty()) {
            PluginPackage latest = findLatestPackage(capCode);
            if (latest == null) {
                throw new IOException("未找到可用版本: " + capCode);
            }
            ver = latest.getVersion();
        }
        return ensurePackage(capCode, ver, capCode);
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

    /** 管理列表：全状态，可按 install_method / 关键字过滤。 */
    public List<CatalogVO> listCatalog(String method, String keyword) {
        QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
        if (method != null && !method.isEmpty()) {
            qw.eq("install_method", method);
        }
        if (keyword != null && !keyword.isEmpty()) {
            qw.and(w -> w.like("name", keyword).or().like("cap_code", keyword));
        }
        qw.orderByDesc("update_time");
        return catalogMapper.selectList(qw).stream().map(CatalogVO::from).collect(Collectors.toList());
    }

    /**
     * 列出某能力码下所有已落盘版本（管控端「历史版本」）。
     *
     * <p>分发模型 A：目录表一个 cap_code 只有一行（当前上架版本），包表可有多行；
     * active 标记哪一行正被目录引用。目录行缺失时全部为 false（可一键切回补建）。
     */
    public List<PluginVersionVO> listVersions(String capCode) {
        QueryWrapper<PluginPackage> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode).orderByDesc("id");
        List<PluginPackage> pkgs = packageMapper.selectList(qw);
        QueryWrapper<CatalogEntity> cq = new QueryWrapper<>();
        cq.eq("cap_code", capCode);
        CatalogEntity catalog = catalogMapper.selectOne(cq);
        String activeVersion = catalog == null ? null : catalog.getVersion();
        return pkgs.stream()
                .map(p -> PluginVersionVO.from(p, p.getVersion() != null && p.getVersion().equals(activeVersion)))
                .collect(Collectors.toList());
    }

    /**
     * 把已存储的某个版本设为市场目录当前上架版本（模型 A 的「回滚」）。
     * 只改 version / 必要时改分发方式，其余运营编辑过的元数据保持不变。
     */
    public void switchActiveVersion(String capCode, String version) {
        PluginPackage pkg = findPackage(capCode, version);
        if (pkg == null || !Files.exists(Paths.get(pkg.getStoragePath()))) {
            throw new IllegalArgumentException("未找到已存储的包: " + capCode + "@" + version);
        }
        QueryWrapper<CatalogEntity> cq = new QueryWrapper<>();
        cq.eq("cap_code", capCode);
        CatalogEntity e = catalogMapper.selectOne(cq);
        if (e == null) {
            // 历史数据可能「包已落盘但目录写入失败」：按 server 分发补建目录行。
            upsertCatalogForServer(capCode, version, null, null, null, null, null, null);
            return;
        }
        e.setVersion(version);
        if (!"server".equals(e.getInstallMethod())) {
            // 切到本地已存储版本时，目录必须指向管控端存储，否则客户端仍按旧的 git/npm 规格安装。
            e.setInstallMethod("server");
            e.setInstallSpec("");
        }
        e.setUpdateTime(LocalDateTime.now());
        catalogMapper.updateById(e);
        publish(CatalogChangeEvent.UPDATED, e.getCapCode(), e.getCapType(), e.getVersion(), e.getStatus());
    }

    /** 更新目录元数据（仅覆盖非空字段）。 */
    public void updateCatalogInfo(PluginInfoRequest req) {
        CatalogEntity e = null;
        if (req.getId() != null) {
            e = catalogMapper.selectById(req.getId());
        } else if (req.getCapCode() != null && req.getVersion() != null) {
            QueryWrapper<CatalogEntity> qw = new QueryWrapper<>();
            qw.eq("cap_code", req.getCapCode()).eq("version", req.getVersion());
            e = catalogMapper.selectOne(qw);
        }
        if (e == null) {
            throw new IllegalArgumentException("未找到对应目录条目（请提供 id 或 capCode+version）");
        }
        // 下架判定用「变更前状态」：只有 1 -> 0 才是真正的下线事件。
        Integer oldStatus = e.getStatus();
        if (req.getName() != null) e.setName(req.getName());
        if (req.getDescription() != null) e.setDescription(req.getDescription());
        if (req.getAuthor() != null) e.setAuthor(req.getAuthor());
        if (req.getCapType() != null) e.setCapType(req.getCapType().toUpperCase());
        if (req.getTags() != null) e.setTags(req.getTags());
        if (req.getCover() != null) e.setCover(req.getCover());
        if (req.getDownloadUrl() != null) e.setDownloadUrl(req.getDownloadUrl());
        if (req.getInstallSpec() != null) e.setInstallSpec(req.getInstallSpec());
        if (req.getInstallMethod() != null) e.setInstallMethod(req.getInstallMethod());
        if (req.getStatus() != null) e.setStatus(req.getStatus());
        if (req.getVersion() != null) e.setVersion(req.getVersion());
        e.setUpdateTime(LocalDateTime.now());
        catalogMapper.updateById(e);
        boolean offline = Integer.valueOf(1).equals(oldStatus) && Integer.valueOf(0).equals(e.getStatus());
        publish(offline ? CatalogChangeEvent.OFFLINE : CatalogChangeEvent.UPDATED,
                e.getCapCode(), e.getCapType(), e.getVersion(), e.getStatus());
    }

    /** 删除目录条目及其所有版本包（文件 + 元数据）。 */
    public void deleteCatalog(Long id) {
        CatalogEntity e = catalogMapper.selectById(id);
        if (e == null) {
            throw new IllegalArgumentException("未找到目录条目 id=" + id);
        }
        String capCode = e.getCapCode();
        QueryWrapper<PluginPackage> qw = new QueryWrapper<>();
        qw.eq("cap_code", capCode);
        List<PluginPackage> pkgs = packageMapper.selectList(qw);
        List<String> failed = new ArrayList<>();
        for (PluginPackage p : pkgs) {
            try {
                Files.deleteIfExists(Paths.get(p.getStoragePath()));
            } catch (IOException ex) {
                failed.add(p.getStoragePath());
            }
        }
        if (!pkgs.isEmpty()) {
            packageMapper.delete(qw);
        }
        catalogMapper.deleteById(id);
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
