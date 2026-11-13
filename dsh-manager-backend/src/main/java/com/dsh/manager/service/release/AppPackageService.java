package com.dsh.manager.service.release;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.dsh.manager.common.VersionCompareUtil;
import com.dsh.manager.domain.entity.AppPackage;
import com.dsh.manager.domain.entity.AppPackageDownloadLog;
import com.dsh.manager.domain.vo.AppPackageVO;
import com.dsh.manager.repository.AppPackageDownloadLogMapper;
import com.dsh.manager.repository.AppPackageMapper;
import com.dsh.manager.service.auth.AuthContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 客户端安装包分发服务。
 *
 * <p>职责边界：只负责「平台资产」的落盘、摘要、发布状态与元数据查询，
 * 不参与插件市场（pnpm/tarball）链路，也不负责生成发布说明。
 *
 * <p>安全约束：上传时按平台白名单校验真实安装后缀并流式计算 sha256，
 * 客户端下载后必须校验摘要才允许拉起安装程序；只有 PUBLISHED 且文件仍存在
 * 的包才会通过 {@code /latest} 下发，避免指向空文件或草稿。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppPackageService {

    public static final String DRAFT = "DRAFT";
    public static final String PUBLISHED = "PUBLISHED";
    public static final String OFFLINE = "OFFLINE";

    /** 客户端下载路径前缀（相对路径，客户端自行拼接 base_url）。 */
    public static final String DOWNLOAD_PREFIX = "/api/v1/client/app-package/download/";

    private static final String STORAGE_ROOT = "./data/app-packages";
    private static final long MAX_FILE_SIZE = 512L * 1024 * 1024;
    private static final Set<String> OS_SET = Set.of("windows", "macos", "linux");
    private static final Set<String> ARCH_SET = Set.of("x86_64", "aarch64", "universal", "");
    private static final Map<String, List<String>> ALLOWED_EXT = Map.of(
            "windows", List.of(".exe", ".msi"),
            "macos", List.of(".app.tar.gz", ".dmg"),
            "linux", List.of(".appimage", ".deb"));

    private final AppPackageMapper mapper;
    private final AppPackageDownloadLogMapper downloadLogMapper;

    /** 管理列表：全状态，按 id 倒序（最新版本在前）。 */
    public List<AppPackageVO> list() {
        return mapper.selectList(new LambdaQueryWrapper<AppPackage>()
                        .orderByDesc(AppPackage::getId))
                .stream().map(this::toVO).toList();
    }

    /**
     * 客户端更新检查：返回该平台「最新已发布」的包，无匹配包返回 null。
     *
     * <p>排序规则与发布说明一致，用 {@link VersionCompareUtil} 按 semver 倒序，
     * 同版本优先精确架构包，其次通用包（arch 为空串），最后按 id 倒序兜底。
     */
    public AppPackageVO latest(String os, String arch) {
        String normalizedOs = normalizeOs(os);
        String normalizedArch = arch == null ? "" : arch.trim().toLowerCase();
        List<AppPackage> rows = mapper.selectList(new LambdaQueryWrapper<AppPackage>()
                .eq(AppPackage::getStatus, PUBLISHED)
                .eq(AppPackage::getOs, normalizedOs));
        final String targetArch = normalizedArch;
        return rows.stream()
                .filter(p -> {
                    String a = p.getArch() == null ? "" : p.getArch();
                    return a.isEmpty() || a.equalsIgnoreCase(targetArch);
                })
                .filter(this::fileExists)
                .sorted((a, b) -> compareForLatest(a, b, targetArch))
                .findFirst().map(this::toVO).orElse(null);
    }

    /**
     * 上传安装包：同 version + os + arch 覆盖文件与摘要（UNIQUE 约束保证单行）。
     *
     * <p>流式写入，不把上百 MB 的安装包整体读进内存，同时计算 sha256。
     */
    public AppPackageVO upload(String version, String os, String arch, String originalFileName,
                               InputStream in, long declaredSize, String notes, boolean mandatory,
                               boolean publishNow, String createBy, String createByName) throws IOException {
        String v = version == null ? "" : version.trim();
        if (!VersionCompareUtil.isValid(v)) {
            throw new IllegalArgumentException("版本号须为 x.y.z 形式，可带预发布后缀");
        }
        String o = normalizeOs(os);
        if (!OS_SET.contains(o)) {
            throw new IllegalArgumentException("不支持的平台：" + o + "，仅支持 windows/macos/linux");
        }
        String a = arch == null ? "" : arch.trim().toLowerCase();
        if (!ARCH_SET.contains(a)) {
            throw new IllegalArgumentException("不支持的架构：" + a);
        }
        String fileName = safeFileName(originalFileName);
        List<String> allowed = ALLOWED_EXT.get(o);
        if (allowed.stream().noneMatch(ext -> fileName.toLowerCase().endsWith(ext))) {
            throw new IllegalArgumentException("平台 " + o + " 只接受 " + String.join(" / ", allowed));
        }

        Path dir = Paths.get(STORAGE_ROOT)
                .resolve(safeSegment(v))
                .resolve(safeSegment(o) + "-" + safeSegment(a.isEmpty() ? "any" : a));
        Files.createDirectories(dir);
        Path target = dir.resolve(fileName);
        String checksum;
        long total;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream raw = in;
                 OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE,
                         StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                byte[] buf = new byte[8192];
                int n;
                total = 0;
                while ((n = raw.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_FILE_SIZE) {
                        throw new IOException("安装包超过 512MB 上限");
                    }
                    md.update(buf, 0, n);
                    out.write(buf, 0, n);
                }
            }
            checksum = toHex(md.digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            Files.deleteIfExists(target);
            throw e instanceof IOException io ? io : new IOException("计算校验和失败", e);
        }
        if (total <= 0) {
            Files.deleteIfExists(target);
            throw new IllegalArgumentException("上传文件为空");
        }

        AppPackage entity = mapper.selectOne(new LambdaQueryWrapper<AppPackage>()
                .eq(AppPackage::getVersion, v)
                .eq(AppPackage::getOs, o)
                .eq(AppPackage::getArch, a));
        boolean insert = entity == null;
        if (insert) {
            entity = new AppPackage();
            entity.setCreateTime(LocalDateTime.now());
            entity.setCreateBy(createBy);
            entity.setCreateByName(createByName);
        }
        // 覆盖上传同样刷新最后操作人：create_by 保留首次上传人，update_by 记录本次操作人。
        entity.setUpdateBy(AuthContext.stableId());
        entity.setUpdateByName(AuthContext.operator());
        entity.setVersion(v);
        entity.setOs(o);
        entity.setArch(a);
        entity.setFileName(fileName);
        entity.setStoragePath(target.toString());
        entity.setFileSize(total);
        entity.setSha256(checksum);
        entity.setStatus(publishNow ? PUBLISHED : DRAFT);
        entity.setNotes(notes);
        entity.setMandatory(mandatory ? 1 : 0);
        entity.setUpdateTime(LocalDateTime.now());
        if (insert) {
            mapper.insert(entity);
        } else {
            mapper.updateById(entity);
        }
        log.info("[AppPackage] 已保存 version={} os={} arch={} size={} sha256={} status={}",
                v, o, a, total, checksum, entity.getStatus());
        return toVO(entity);
    }

    /** 下载：只允许已发布包，且文件必须仍在磁盘上；同时返回实体供下载记录取版本快照。 */
    public AppPackage requireDownloadable(Long id) throws IOException {
        AppPackage p = mapper.selectById(id);
        if (p == null) {
            throw new IOException("安装包不存在");
        }
        if (!PUBLISHED.equals(p.getStatus())) {
            throw new IOException("安装包未发布，不能下载");
        }
        Path path = p.getStoragePath() == null ? null : Paths.get(p.getStoragePath());
        if (path == null || !Files.isRegularFile(path)) {
            throw new IOException("安装包文件已丢失，请在管控端重新上传");
        }
        return p;
    }

    public Path resolveForDownload(Long id) throws IOException {
        return Paths.get(requireDownloadable(id).getStoragePath());
    }

    /**
     * 追加一条下载记录。审计写入失败（含幂等键重复）绝不影响文件下载本身，
     * 因此在服务层吞掉异常只记日志；流式返回不受阻塞。
     */
    public void recordDownload(AppPackageDownloadLog entry) {
        try {
            if (entry.getDownloadTime() == null) {
                entry.setDownloadTime(LocalDateTime.now());
            }
            if (entry.getCreateTime() == null) {
                entry.setCreateTime(entry.getDownloadTime());
            }
            downloadLogMapper.insert(entry);
        } catch (Exception e) {
            log.warn("[AppPackage] 下载记录写入失败（不影响下载）packageId={} reason={}",
                    entry.getPackageId(), e.getMessage());
        }
    }

    /** 管控端下载记录：按时间倒序取最近 N 条，硬上限 500 防止拖库。 */
    public List<AppPackageDownloadLog> listDownloadLogs(int limit) {
        int size = Math.max(1, Math.min(limit <= 0 ? 100 : limit, 500));
        return downloadLogMapper.selectList(new LambdaQueryWrapper<AppPackageDownloadLog>()
                .orderByDesc(AppPackageDownloadLog::getId)
                .last("LIMIT " + size));
    }

    public AppPackageVO setStatus(Long id, String status) {
        AppPackage p = mapper.selectById(id);
        if (p == null) {
            throw new IllegalArgumentException("安装包不存在");
        }
        p.setStatus(status);
        p.setUpdateBy(AuthContext.stableId());
        p.setUpdateByName(AuthContext.operator());
        p.setUpdateTime(LocalDateTime.now());
        mapper.updateById(p);
        return toVO(p);
    }

    /** 删除记录与磁盘文件（管理端显式操作，不触碰其他包）。 */
    public void delete(Long id) throws IOException {
        AppPackage p = mapper.selectById(id);
        if (p == null) {
            return;
        }
        mapper.deleteById(id);
        if (p.getStoragePath() != null) {
            Files.deleteIfExists(Paths.get(p.getStoragePath()));
        }
    }

    private int compareForLatest(AppPackage a, AppPackage b, String targetArch) {
        int byVersion = VersionCompareUtil.compare(b.getVersion(), a.getVersion());
        if (byVersion != 0) {
            return byVersion;
        }
        boolean exactA = targetArch.equalsIgnoreCase(a.getArch());
        boolean exactB = targetArch.equalsIgnoreCase(b.getArch());
        if (exactA != exactB) {
            return exactA ? -1 : 1;
        }
        return Long.compare(b.getId(), a.getId());
    }

    private boolean fileExists(AppPackage p) {
        return p.getStoragePath() != null && Files.isRegularFile(Paths.get(p.getStoragePath()));
    }

    private AppPackageVO toVO(AppPackage p) {
        AppPackageVO vo = new AppPackageVO();
        vo.setId(p.getId());
        vo.setVersion(p.getVersion());
        vo.setOs(p.getOs());
        vo.setArch(p.getArch());
        vo.setFileName(p.getFileName());
        vo.setFileSize(p.getFileSize());
        vo.setSha256(p.getSha256());
        vo.setStatus(p.getStatus());
        vo.setNotes(p.getNotes());
        vo.setMandatory(p.getMandatory() != null && p.getMandatory() == 1);
        vo.setDownloadPath(DOWNLOAD_PREFIX + p.getId());
        vo.setCreateBy(p.getCreateBy());
        vo.setCreateByName(p.getCreateByName());
        vo.setCreateTime(p.getCreateTime());
        vo.setUpdateBy(p.getUpdateBy());
        vo.setUpdateByName(p.getUpdateByName());
        vo.setUpdateTime(p.getUpdateTime());
        return vo;
    }

    private static String normalizeOs(String os) {
        String v = os == null ? "" : os.trim().toLowerCase();
        if (v.equals("darwin") || v.equals("osx")) {
            return "macos";
        }
        if (v.equals("win32")) {
            return "windows";
        }
        return v;
    }

    /** 只保留文件名部分，并把路径分隔符与空白替换掉，杜绝路径穿越。 */
    private static String safeFileName(String raw) {
        String name = raw == null ? "" : Paths.get(raw.replace('\\', '/')).getFileName().toString();
        String safe = safeSegment(name);
        return safe.isEmpty() ? "installer.bin" : safe;
    }

    private static String safeSegment(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : raw.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) b;
            sb.append(Character.isLetterOrDigit(c) || c == '.' || c == '-' || c == '_' ? c : '_');
        }
        String value = sb.toString().replace("..", "_");
        return value.isEmpty() ? "unknown" : value;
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
}
