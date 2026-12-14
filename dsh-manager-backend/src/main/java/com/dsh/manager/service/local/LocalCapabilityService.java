package com.dsh.manager.service.local;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.dsh.manager.domain.dto.LocalCapabilityShareRequest;
import com.dsh.manager.domain.entity.LocalCapability;
import com.dsh.manager.domain.entity.LocalCapabilityShare;
import com.dsh.manager.domain.vo.LocalCapabilityVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.repository.LocalCapabilityMapper;
import com.dsh.manager.repository.LocalCapabilityShareMapper;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.plugin.PluginSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 客户端本地插件/技能：上传登记、共享配置、可见性判定与下载寻址。
 *
 * <p>三条硬规则：
 * <ol>
 *   <li><b>同维度不重复</b>：同一上传者 + 类型 + 名字唯一（库层唯一键 + 这里先查后插，
 *       给出可读报错而不是 500）；</li>
 *   <li><b>默认不共享</b>：新上传一律 PRIVATE，只有 {@link #replaceShares} 写入目标后
 *       才变 SHARED；收回即删行；</li>
 *   <li><b>共享要同时命中「给谁」和「在哪」</b>：主体（客户端/用户/分组/角色）与
 *       目标（profile/工作台）必须同时满足，缺一不可。</li>
 * </ol>
 *
 * <p>落盘目录与市场包分开（{@code <storage-parent>/local-capabilities/...}），
 * 避免和目录包混在一起被清理任务误删。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocalCapabilityService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Set<String> SUBJECT_TYPES = Set.of("CLIENT", "USER", "GROUP", "ROLE");
    private static final Set<String> TARGET_TYPES = Set.of("PROFILE", "WORKSPACE");

    private final LocalCapabilityMapper mapper;
    private final LocalCapabilityShareMapper shareMapper;
    private final PluginSettingService settingService;

    /** 调用方上下文：决定「共享给谁/在哪」是否命中自己。 */
    public record AccessView(String sub, String username, List<String> roles, List<String> groups,
                             String clientId, String profile, String workspace) {

        public static AccessView of(OidcPrincipal p, List<String> groups, String clientId,
                                    String profile, String workspace) {
            return new AccessView(p == null ? "" : p.sub(),
                    p == null ? "" : p.username(),
                    p == null ? List.of() : p.roles(),
                    groups == null ? List.of() : groups,
                    clientId == null ? "" : clientId,
                    profile == null ? "" : profile,
                    workspace == null ? "" : workspace);
        }
    }

    // ===================== 上传登记 =====================

    /**
     * 上传一个本地能力包。
     *
     * <p>客户端默认上传、可在设置里关掉；关掉时根本不会调这个接口，
     * 本地照常安装，只是管控端没有这条记录，也就无法共享。
     */
    public LocalCapabilityVO upload(String capType, String capName, String version, String description,
                                    String clientId, OidcPrincipal principal, MultipartFile file) {
        String type = normalizeType(capType);
        String name = requireText(capName, "能力名称不能为空");
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "安装包为空");
        }
        String ownerSub = principal == null ? "" : principal.sub();
        if (ownerSub.isBlank()) {
            throw new BizException(ErrorCode.AUTH_FAILED, "缺少登录身份，无法登记本地上传");
        }
        LocalCapability exists = mapper.selectOne(new QueryWrapper<LocalCapability>()
                .eq("owner_sub", ownerSub).eq("cap_type", type).eq("cap_name", name));
        if (exists != null) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "你已上传过同名" + kindText(type) + "「" + name + "」，请先删除旧记录或改名后再传");
        }

        Path target = targetPath(type, ownerSub, name, safeName(file.getOriginalFilename()));
        try {
            Files.createDirectories(target.getParent());
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "创建本地能力存储目录失败：" + e.getMessage());
        }
        long size;
        String checksum;
        try (InputStream in = file.getInputStream(); OutputStream out = Files.newOutputStream(target)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            size = 0;
            int n;
            while ((n = in.read(buffer)) > 0) {
                digest.update(buffer, 0, n);
                out.write(buffer, 0, n);
                size += n;
            }
            checksum = toHex(digest.digest());
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "保存安装包失败：" + e.getMessage());
        }

        LocalDateTime now = LocalDateTime.now();
        LocalCapability entity = new LocalCapability();
        entity.setCapUid(UUID.randomUUID().toString());
        entity.setOwnerSub(ownerSub);
        entity.setOwnerName(principal.operatorName());
        entity.setOwnerClientId(clientId == null ? "" : clientId);
        entity.setCapType(type);
        entity.setCapName(name);
        entity.setCapVersion(version == null || version.isBlank() ? "0.0.0" : version.trim());
        entity.setDescription(description == null ? "" : description.trim());
        entity.setFileName(target.getFileName().toString());
        entity.setStoragePath(target.toString());
        entity.setSizeBytes(size);
        entity.setChecksum(checksum);
        entity.setShareScope("PRIVATE");
        entity.setCreateTime(now);
        entity.setUpdateTime(now);
        mapper.insert(entity);
        log.info("[LocalCap] 登记 capType={} name={} owner={} size={} path={}",
                type, name, ownerSub, size, target);
        return toVO(entity, List.of());
    }

    // ===================== 查询 =====================

    /** 管理端列表：全量（可按类型/关键字过滤），带共享明细。 */
    public List<LocalCapabilityVO> listForConsole(String capType, String keyword) {
        QueryWrapper<LocalCapability> qw = new QueryWrapper<>();
        if (capType != null && !capType.isBlank()) {
            qw.eq("cap_type", normalizeType(capType));
        }
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like("cap_name", keyword.trim()).or().like("owner_name", keyword.trim()));
        }
        qw.orderByDesc("update_time");
        List<LocalCapability> rows = mapper.selectList(qw);
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> ids = rows.stream().map(LocalCapability::getId).collect(Collectors.toList());
        List<LocalCapabilityShare> allShares = shareMapper.selectList(
                new QueryWrapper<LocalCapabilityShare>().in("local_id", ids));
        return rows.stream().map(row -> toVO(row, allShares.stream()
                .filter(s -> s.getLocalId().equals(row.getId()))
                .collect(Collectors.toList()))).collect(Collectors.toList());
    }

    /** 当前用户自己上传的记录（客户端「我的上传」）。 */
    public List<LocalCapabilityVO> listMine(OidcPrincipal principal) {
        if (principal == null || principal.sub() == null || principal.sub().isBlank()) {
            return List.of();
        }
        List<LocalCapability> rows = mapper.selectList(new QueryWrapper<LocalCapability>()
                .eq("owner_sub", principal.sub()).orderByDesc("update_time"));
        return rows.stream().map(row -> toVO(row, sharesOf(row.getId()))).collect(Collectors.toList());
    }

    /**
     * 共享给当前调用方的本地能力（客户端「共享给我」）。
     *
     * <p>主体命中且目标命中当前 profile / 工作台才算；自己上传的也会出现在这里
     * （{@code matchedBy=OWNER}），方便换台机器重新拉回自己的包。
     */
    public List<LocalCapabilityVO> listAvailable(OidcPrincipal principal, String clientId,
                                                 String profile, String workspace) {
        List<String> groups = groupsOf(principal);
        AccessView view = AccessView.of(principal, groups, clientId, profile, workspace);
        List<LocalCapability> shared = mapper.selectList(new QueryWrapper<LocalCapability>()
                .eq("share_scope", "SHARED").orderByDesc("update_time"));
        List<LocalCapabilityVO> result = new ArrayList<>();
        for (LocalCapability cap : shared) {
            if (isOwner(cap, view)) {
                result.add(clientVO(cap, "OWNER"));
                continue;
            }
            String matched = matchShare(cap, view);
            if (matched != null) {
                result.add(clientVO(cap, matched));
            }
        }
        // 自己没共享出去的那部分也一并返回，客户端才知道「本机装过什么」
        List<LocalCapability> mine = mapper.selectList(new QueryWrapper<LocalCapability>()
                .eq("owner_sub", view.sub()));
        Set<String> seen = result.stream().map(LocalCapabilityVO::getCapUid).collect(Collectors.toSet());
        for (LocalCapability cap : mine) {
            if (seen.add(cap.getCapUid())) {
                result.add(clientVO(cap, "OWNER"));
            }
        }
        return result;
    }

    /** 下载前鉴权 + 定位文件：本人或共享命中才允许，否则 403。 */
    public Path resolveForDownload(String capUid, OidcPrincipal principal, String clientId,
                                   String profile, String workspace) {
        LocalCapability cap = requireByUid(capUid);
        AccessView view = AccessView.of(principal, groupsOf(principal), clientId, profile, workspace);
        if (!isOwner(cap, view) && matchShare(cap, view) == null) {
            throw new BizException(ErrorCode.FORBIDDEN, "该本地能力未共享给你，或共享目标与当前 profile/工作台不一致");
        }
        Path path = Paths.get(cap.getStoragePath());
        if (!Files.isRegularFile(path)) {
            throw new BizException(ErrorCode.CATALOG_NOT_FOUND, "安装包已不在管控端存储中，请让上传者重新上传");
        }
        return path;
    }

    // ===================== 共享配置 =====================

    /** 整体替换某条本地能力的共享目标；空数组 = 收回全部共享。 */
    @Transactional
    public LocalCapabilityVO replaceShares(String capUid, LocalCapabilityShareRequest request) {
        LocalCapability cap = requireByUid(capUid);
        List<LocalCapabilityShareRequest.ShareItem> items = request == null || request.getShares() == null
                ? List.of() : request.getShares();
        Set<String> seen = new HashSet<>();
        List<LocalCapabilityShare> rows = new ArrayList<>();
        for (LocalCapabilityShareRequest.ShareItem item : items) {
            String subjectType = upper(item.getSubjectType(), "共享主体类型");
            String targetType = upper(item.getTargetType(), "共享目标类型");
            if (!SUBJECT_TYPES.contains(subjectType)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "不支持的共享主体类型：" + subjectType);
            }
            if (!TARGET_TYPES.contains(targetType)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "共享目标只能是 PROFILE 或 WORKSPACE");
            }
            String subject = requireText(item.getSubjectValue(), "共享主体值不能为空");
            String target = requireText(item.getTargetCode(), "共享目标编码不能为空");
            String key = subjectType + "|" + subject + "|" + targetType + "|" + target;
            if (!seen.add(key)) {
                continue;
            }
            LocalCapabilityShare row = new LocalCapabilityShare();
            row.setLocalId(cap.getId());
            row.setSubjectType(subjectType);
            row.setSubjectValue(subject);
            row.setTargetType(targetType);
            row.setTargetCode(target);
            row.setCreateTime(LocalDateTime.now());
            rows.add(row);
        }
        shareMapper.delete(new QueryWrapper<LocalCapabilityShare>().eq("local_id", cap.getId()));
        for (LocalCapabilityShare row : rows) {
            shareMapper.insert(row);
        }
        cap.setShareScope(rows.isEmpty() ? "PRIVATE" : "SHARED");
        cap.setUpdateTime(LocalDateTime.now());
        mapper.updateById(cap);
        return toVO(cap, rows);
    }

    /** 删除：上传者本人或管理端（{@code admin=true}）。同时清理共享与文件。 */
    @Transactional
    public void delete(String capUid, OidcPrincipal principal, boolean admin) {
        LocalCapability cap = requireByUid(capUid);
        AccessView view = AccessView.of(principal, List.of(), "", "", "");
        if (!admin && !isOwner(cap, view)) {
            throw new BizException(ErrorCode.FORBIDDEN, "只能删除自己上传的本地能力");
        }
        shareMapper.delete(new QueryWrapper<LocalCapabilityShare>().eq("local_id", cap.getId()));
        mapper.deleteById(cap.getId());
        try {
            Files.deleteIfExists(Paths.get(cap.getStoragePath()));
        } catch (IOException e) {
            log.warn("[LocalCap] 删除安装包失败 path={} err={}", cap.getStoragePath(), e.getMessage());
        }
    }

    // ===================== 内部 =====================

    private boolean isOwner(LocalCapability cap, AccessView view) {
        return !view.sub().isBlank() && view.sub().equals(cap.getOwnerSub());
    }

    /** 命中返回主体类型（CLIENT/USER/GROUP/ROLE），未命中返回 null。 */
    private String matchShare(LocalCapability cap, AccessView view) {
        List<LocalCapabilityShare> shares = sharesOf(cap.getId());
        for (LocalCapabilityShare share : shares) {
            if (!targetMatches(share, view)) {
                continue;
            }
            if (subjectMatches(share, view)) {
                return share.getSubjectType();
            }
        }
        return null;
    }

    private boolean targetMatches(LocalCapabilityShare share, AccessView view) {
        if ("PROFILE".equals(share.getTargetType())) {
            return !view.profile().isBlank() && share.getTargetCode().equalsIgnoreCase(view.profile());
        }
        if ("WORKSPACE".equals(share.getTargetType())) {
            return !view.workspace().isBlank() && share.getTargetCode().equalsIgnoreCase(view.workspace());
        }
        return false;
    }

    private boolean subjectMatches(LocalCapabilityShare share, AccessView view) {
        String value = share.getSubjectValue();
        switch (share.getSubjectType()) {
            case "CLIENT":
                return !view.clientId().isBlank()
                        && (normalizeClient(value).equals(normalizeClient(view.clientId())));
            case "USER":
                return (!view.sub().isBlank() && value.equals(view.sub()))
                        || (!view.username().isBlank() && value.equalsIgnoreCase(view.username()));
            case "GROUP":
                return view.groups().stream().anyMatch(g -> g.equalsIgnoreCase(value));
            case "ROLE":
                return view.roles().stream().anyMatch(r -> r.equalsIgnoreCase(value));
            default:
                return false;
        }
    }

    /** MAC 分隔符与大小写归一，避免 AA:BB 与 aa-bb 视为不同客户端。 */
    private String normalizeClient(String raw) {
        return raw == null ? "" : raw.replace(":", "").replace("-", "").toLowerCase(Locale.ROOT);
    }

    private List<String> groupsOf(OidcPrincipal principal) {
        if (principal == null || principal.sub() == null || principal.sub().isBlank()) {
            return List.of();
        }
        try {
            return mapper.selectGroupCodesBySub(principal.sub());
        } catch (Exception e) {
            log.warn("[LocalCap] 查询用户分组失败 sub={} err={}", principal.sub(), e.getMessage());
            return List.of();
        }
    }

    private List<LocalCapabilityShare> sharesOf(Long localId) {
        return shareMapper.selectList(new QueryWrapper<LocalCapabilityShare>()
                .eq("local_id", localId).orderByAsc("id"));
    }

    private LocalCapability requireByUid(String capUid) {
        LocalCapability cap = mapper.selectOne(new QueryWrapper<LocalCapability>()
                .eq("cap_uid", requireText(capUid, "缺少能力标识")));
        if (cap == null) {
            throw new BizException(ErrorCode.CATALOG_NOT_FOUND, "本地能力不存在或已被删除");
        }
        return cap;
    }

    private Path targetPath(String type, String ownerSub, String name, String fileName) {
        Path root = Paths.get(settingService.getStoragePath()).toAbsolutePath().getParent();
        if (root == null) {
            root = Paths.get(".").toAbsolutePath();
        }
        String dir = type.equals("SKILL") ? "skills" : "plugins";
        return root.resolve("local-capabilities").resolve(dir)
                .resolve(sanitize(ownerSub)).resolve(sanitize(name))
                .resolve(fileName);
    }

    private LocalCapabilityVO toVO(LocalCapability cap, List<LocalCapabilityShare> shares) {
        LocalCapabilityVO vo = baseVO(cap);
        vo.setShareScope(cap.getShareScope());
        vo.setShares(shares.stream().map(s -> {
            LocalCapabilityVO.ShareVO sv = new LocalCapabilityVO.ShareVO();
            sv.setSubjectType(s.getSubjectType());
            sv.setSubjectValue(s.getSubjectValue());
            sv.setTargetType(s.getTargetType());
            sv.setTargetCode(s.getTargetCode());
            return sv;
        }).collect(Collectors.toList()));
        return vo;
    }

    private LocalCapabilityVO clientVO(LocalCapability cap, String matchedBy) {
        LocalCapabilityVO vo = baseVO(cap);
        vo.setShareScope(cap.getShareScope());
        vo.setMatchedBy(matchedBy);
        vo.setDownloadPath("/api/v1/capability/local/" + cap.getCapUid() + "/download");
        return vo;
    }

    private LocalCapabilityVO baseVO(LocalCapability cap) {
        LocalCapabilityVO vo = new LocalCapabilityVO();
        vo.setCapUid(cap.getCapUid());
        vo.setCapType(cap.getCapType());
        vo.setCapName(cap.getCapName());
        vo.setCapVersion(cap.getCapVersion());
        vo.setDescription(cap.getDescription());
        vo.setOwnerName(cap.getOwnerName());
        vo.setOwnerClientId(cap.getOwnerClientId());
        vo.setSizeBytes(cap.getSizeBytes());
        vo.setChecksum(cap.getChecksum());
        vo.setCreateTime(cap.getCreateTime() == null ? "" : cap.getCreateTime().format(TS));
        return vo;
    }

    /** 类型归一：非 SKILL 一律 PLUGIN（与市场目录口径一致）。 */
    private String normalizeType(String type) {
        return "SKILL".equalsIgnoreCase(type) ? "SKILL" : "PLUGIN";
    }

    private String kindText(String type) {
        return type.equals("SKILL") ? "技能" : "插件";
    }

    private String upper(String raw, String label) {
        return requireText(raw, label + "不能为空").toUpperCase(Locale.ROOT);
    }

    private String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, message);
        }
        return value.trim();
    }

    private String safeName(String original) {
        String name = sanitize(original == null ? "" : original);
        return name.isBlank() ? "package.tgz" : name;
    }

    /** 文件名/路径片段消毒：只留安全字符，杜绝 ../ 穿越。 */
    private String sanitize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("[\\\\/:*?\"<>|\\s]", "_").replace("..", "_").trim();
    }

    private String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
