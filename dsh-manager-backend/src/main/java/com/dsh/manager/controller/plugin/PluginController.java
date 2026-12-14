package com.dsh.manager.controller.plugin;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.ContentDispositionUtils;
import com.dsh.manager.domain.dto.ClientAccessContext;
import com.dsh.manager.domain.dto.PluginInfoRequest;
import com.dsh.manager.domain.dto.PluginPullRequest;
import com.dsh.manager.domain.dto.PluginSettingRequest;
import com.dsh.manager.domain.vo.CatalogDeleteResultVO;
import com.dsh.manager.domain.vo.CatalogRefsVO;
import com.dsh.manager.domain.vo.CatalogVO;
import com.dsh.manager.domain.vo.PluginVersionVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.CallerAccessContextService;
import com.dsh.manager.service.plugin.CatalogReferenceService;
import com.dsh.manager.service.plugin.PluginService;
import com.dsh.manager.service.plugin.PluginSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * 插件/技能分发中枢接口（受 {@code AuthFilter} 保护，共享 Token）。
 *
 * <p>路径前缀 {@code /api/v1/plugin}。端点：
 * <ul>
 *   <li>GET  /list — 管理列表（全状态，可按 install_method/keyword 过滤）</li>
 *   <li>POST /upload — 上传包（multipart，同 capCode+version 覆盖）</li>
 *   <li>POST /pull — 一键从源 registry 拉取缓存</li>
 *   <li>GET  /{capCode}/download?version= — 客户端下载（本地优先 + 缺包自动回源）</li>
 *   <li>GET  /{capCode}/versions — 历史版本列表（模型 A：目录只上架一个，包可多版本）</li>
 *   <li>PUT  /{capCode}/active?version= — 把某个已存版本设为当前上架版本（回滚）</li>
 *   <li>PUT  /info — 更新目录元数据</li>
 *   <li>DELETE /{id} — 删除目录条目及其包</li>
 *   <li>GET/PUT /setting — 读写源地址 / 存储路径</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/plugin")
@RequiredArgsConstructor
public class PluginController {

    private final PluginService pluginService;
    private final PluginSettingService settingService;
    private final CatalogReferenceService referenceService;
    private final AccessGuard accessGuard;
    private final CallerAccessContextService callerAccessContext;

    @GetMapping("/list")
    public ApiResult<List<CatalogVO>> list(@RequestParam(required = false) String method,
                                           @RequestParam(required = false) String keyword,
                                           @RequestParam(required = false) String capType) {
        return ApiResult.success(pluginService.listCatalog(method, keyword, capType));
    }

    @PostMapping("/upload")
    public ApiResult<?> upload(@RequestParam("file") MultipartFile file,
                               @RequestParam("capCode") String capCode,
                               @RequestParam("version") String version,
                               @RequestParam(value = "name", required = false) String name,
                               @RequestParam(value = "description", required = false) String description,
                               @RequestParam(value = "author", required = false) String author,
                               @RequestParam(value = "capType", required = false) String capType,
                               @RequestParam(value = "entryId", required = false) String entryId,
                               @RequestParam(value = "tags", required = false) String tags,
                               @RequestParam(value = "cover", required = false) String cover,
                               @RequestParam(value = "accessRule", required = false) String accessRule) {
        try {
            if (file == null || file.isEmpty()) {
                return ApiResult.fail(1, "上传文件为空");
            }
            pluginService.storeUpload(capCode, version, file.getOriginalFilename(), file.getInputStream(), file.getSize(), capType);
            pluginService.upsertCatalogForServer(capCode, version, name, description, author, capType, tags, cover, entryId, accessRule);
            // 上传的 tgz 就在本地：解析 package.json 自动填「适用 dsh 版本」，省掉人工手写。
            pluginService.deriveRangeFromLocal(capType, capCode, version);
            return ApiResult.success(Map.of("capCode", capCode, "version", version));
        } catch (Exception e) {
            log.error("[Plugin] 上传失败 capCode={} version={}", capCode, version, e);
            return ApiResult.fail(1, "上传失败: " + e.getMessage());
        }
    }

    @PostMapping("/pull")
    public ApiResult<?> pull(@RequestBody PluginPullRequest req) {
        // 一键拉取是按「npm 包名 + 版本」从 registry 拼 tarball 地址拉取的，只对作为
        // npm/cordis 包发布的插件成立。技能/SKILL.md 目录与配方不是 npm 包，不能这样拉，
        // 请在管理端用「上传包」入口添加；这里做服务端兜底，防止绕过 UI 直接调接口。
        String capType = req.getCapType();
        if (capType != null && !"PLUGIN".equalsIgnoreCase(capType)) {
            return ApiResult.fail(1, "一键拉取仅支持插件（PLUGIN）；技能与配方请通过上传包添加");
        }
        try {
            Path p = pluginService.pullFromRegistry(req.getCapCode(), req.getVersion(), req.getPkg(),
                    req.getSourceUrl(), capType, req.getEntryId());
            return ApiResult.success(Map.of("path", p.toString(), "sourceType", "mirror"));
        } catch (Exception e) {
            log.error("[Plugin] 拉取失败 {}", req, e);
            return ApiResult.fail(1, "拉取失败: " + e.getMessage());
        }
    }

    /**
     * 按本地已落盘的包解析其要求的 dsh 运行时区间（管理端「按包解析」按钮用）。
     *
     * <p>解析依据是包内 package.json 对 @deepseek-ai/dsh-shell-env、dsh-system-prompt 的声明，
     * 与 dsh 安装时校验的那份 requirements 同源，所以能提前判断兼容性。
     */
    @GetMapping("/dsh-range")
    public ApiResult<?> dshRange(@RequestParam String capCode,
                                 @RequestParam String version,
                                 @RequestParam(value = "capType", required = false, defaultValue = "PLUGIN") String capType) {
        String range = pluginService.deriveRangeFromLocal(capType, capCode, version);
        if (range == null) {
            return ApiResult.fail(1, "本地没有该版本的包，无法解析 package.json");
        }
        return ApiResult.success(Map.of("dshVersionRange", range));
    }

    @GetMapping("/{capCode}/download")
    public ResponseEntity<?> download(@PathVariable String capCode,
                                      @RequestParam(required = false) String version,
                                      @RequestParam(value = "capType", required = false, defaultValue = "PLUGIN") String capType,
                                      @RequestParam(required = false) String clientMac,
                                      @RequestParam(required = false) String clientIp,
                                      @RequestParam(required = false) String clientUser,
                                      @RequestParam(required = false) String clientTenant,
                                      @RequestParam(required = false) String clientWorkspace) {
        try {
            // V24 访问准入：管控端管理下载豁免；桌面客户端按上报上下文 + 登录身份（组/角色/用户）匹配访问条件。
            if (!accessGuard.isConsoleClient()) {
                ClientAccessContext ctx = callerAccessContext.of(
                        clientMac, clientIp, clientUser, clientTenant, clientWorkspace);
                if (!pluginService.isAccessAllowed(capType, capCode, ctx)) {
                    return ResponseEntity.status(403).body(ApiResult.fail(403, "当前客户端不满足该能力的访问条件"));
                }
            }
            Path file = pluginService.resolveForDownload(capType, capCode, version);
            if (!Files.exists(file)) {
                return ResponseEntity.status(404).body(ApiResult.fail(404, "未找到包"));
            }
            FileSystemResource resource = new FileSystemResource(file);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            ContentDispositionUtils.attachment(file.getFileName().toString()))
                    .contentLength(Files.size(file))
                    .body(resource);
        } catch (Exception e) {
            log.error("[Plugin] 下载失败 capType={} capCode={} version={}", capType, capCode, version, e);
            return ResponseEntity.status(500).body(ApiResult.fail(1, "下载失败: " + e.getMessage()));
        }
    }

    /** 历史版本：列出该能力码下所有已落盘包，active 标记当前上架版本。 */
    @GetMapping("/{capCode}/versions")
    public ApiResult<List<PluginVersionVO>> versions(@PathVariable String capCode,
                                                     @RequestParam(value = "capType", required = false, defaultValue = "PLUGIN") String capType) {
        return ApiResult.success(pluginService.listVersions(capType, capCode));
    }

    /** 回滚：把某个已存版本设为市场目录当前上架版本。 */
    @PutMapping("/{capCode}/active")
    public ApiResult<?> active(@PathVariable String capCode,
                               @RequestParam String version,
                               @RequestParam(value = "capType", required = false, defaultValue = "PLUGIN") String capType) {
        try {
            pluginService.switchActiveVersion(capType, capCode, version);
            return ApiResult.success();
        } catch (IllegalArgumentException e) {
            return ApiResult.fail(1, e.getMessage());
        } catch (Exception e) {
            log.error("[Plugin] 切换上架版本失败 capType={} capCode={} version={}", capType, capCode, version, e);
            return ApiResult.fail(1, "切换失败: " + e.getMessage());
        }
    }

    @PutMapping("/info")
    public ApiResult<?> info(@RequestBody PluginInfoRequest req) {
        try {
            pluginService.updateCatalogInfo(req);
            return ApiResult.success();
        } catch (Exception e) {
            log.error("[Plugin] 更新信息失败 {}", req, e);
            return ApiResult.fail(1, "更新失败: " + e.getMessage());
        }
    }

    /**
     * 引用检查：该插件/技能当前被哪些工作台（及归属 profile）引用。
     *
     * <p>删除前的前置判断与「引用」按钮共用同一份数据源。
     */
    @GetMapping("/{id}/references")
    public ApiResult<CatalogRefsVO> references(@PathVariable Long id,
                                              @RequestParam(value = "capType", required = false,
                                                      defaultValue = "PLUGIN") String capType) {
        try {
            return ApiResult.success(referenceService.references(capType, id));
        } catch (BizException e) {
            return ApiResult.fail(e.getErrorCode().getCode(), e.getMessage());
        } catch (Exception e) {
            log.error("[Plugin] 查询引用失败 capType={} id={}", capType, id, e);
            return ApiResult.fail(1, "查询引用失败: " + e.getMessage());
        }
    }

    /**
     * 删除目录条目及其所有版本包。
     *
     * <p>默认受引用保护：仍被工作台引用时拒绝删除；{@code force=true} 时强制删除，
     * 会摘掉工作台里的引用，并通知/断开正在使用这些工作台或 profile 的客户端。
     */
    @DeleteMapping("/{id}")
    public ApiResult<CatalogDeleteResultVO> delete(@PathVariable Long id,
                                                  @RequestParam(value = "capType", required = false,
                                                          defaultValue = "PLUGIN") String capType,
                                                  @RequestParam(value = "force", required = false,
                                                          defaultValue = "false") boolean force,
                                                  @RequestParam(value = "reason", required = false) String reason) {
        try {
            return ApiResult.success(referenceService.delete(capType, id, force, reason));
        } catch (BizException e) {
            return ApiResult.fail(e.getErrorCode().getCode(), e.getMessage());
        } catch (Exception e) {
            log.error("[Plugin] 删除失败 capType={} id={} force={}", capType, id, force, e);
            return ApiResult.fail(1, "删除失败: " + e.getMessage());
        }
    }

    @GetMapping("/setting")
    public ApiResult<?> setting() {
        return ApiResult.success(settingService.getSettings());
    }

    @PutMapping("/setting")
    public ApiResult<?> saveSetting(@RequestBody PluginSettingRequest req) {
        if (req.getSourceBaseUrl() != null && !req.getSourceBaseUrl().isEmpty()) {
            settingService.save(PluginSettingService.KEY_SOURCE_BASE_URL, req.getSourceBaseUrl(),
                    "插件/技能共用的源 registry 基址（npm registry 风格取包）");
        }
        if (req.getStoragePath() != null && !req.getStoragePath().isEmpty()) {
            settingService.save(PluginSettingService.KEY_STORAGE_PATH, req.getStoragePath(),
                    "插件/技能共用的本地存储根目录（按 capType 分层）");
        }
        return ApiResult.success(settingService.getSettings());
    }
}
