package com.dsh.manager.controller.plugin;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.PluginInfoRequest;
import com.dsh.manager.domain.dto.PluginPullRequest;
import com.dsh.manager.domain.dto.PluginSettingRequest;
import com.dsh.manager.domain.vo.CatalogVO;
import com.dsh.manager.domain.vo.PluginVersionVO;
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
 * 插件分发中枢接口（受 {@code AuthFilter} 保护，共享 Token）。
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

    @GetMapping("/list")
    public ApiResult<List<CatalogVO>> list(@RequestParam(required = false) String method,
                                           @RequestParam(required = false) String keyword) {
        return ApiResult.success(pluginService.listCatalog(method, keyword));
    }

    @PostMapping("/upload")
    public ApiResult<?> upload(@RequestParam("file") MultipartFile file,
                               @RequestParam("capCode") String capCode,
                               @RequestParam("version") String version,
                               @RequestParam(value = "name", required = false) String name,
                               @RequestParam(value = "description", required = false) String description,
                               @RequestParam(value = "author", required = false) String author,
                               @RequestParam(value = "capType", required = false) String capType,
                               @RequestParam(value = "tags", required = false) String tags,
                               @RequestParam(value = "cover", required = false) String cover) {
        try {
            if (file == null || file.isEmpty()) {
                return ApiResult.fail(1, "上传文件为空");
            }
            pluginService.storeUpload(capCode, version, file.getOriginalFilename(), file.getInputStream(), file.getSize());
            pluginService.upsertCatalogForServer(capCode, version, name, description, author, capType, tags, cover);
            return ApiResult.success(Map.of("capCode", capCode, "version", version));
        } catch (Exception e) {
            log.error("[Plugin] 上传失败 capCode={} version={}", capCode, version, e);
            return ApiResult.fail(1, "上传失败: " + e.getMessage());
        }
    }

    @PostMapping("/pull")
    public ApiResult<?> pull(@RequestBody PluginPullRequest req) {
        try {
            Path p = pluginService.pullFromRegistry(req.getCapCode(), req.getVersion(), req.getPkg(), req.getSourceUrl());
            return ApiResult.success(Map.of("path", p.toString(), "sourceType", "mirror"));
        } catch (Exception e) {
            log.error("[Plugin] 拉取失败 {}", req, e);
            return ApiResult.fail(1, "拉取失败: " + e.getMessage());
        }
    }

    @GetMapping("/{capCode}/download")
    public ResponseEntity<?> download(@PathVariable String capCode,
                                      @RequestParam(required = false) String version) {
        try {
            Path file = pluginService.resolveForDownload(capCode, version);
            if (!Files.exists(file)) {
                return ResponseEntity.status(404).body(ApiResult.fail(404, "未找到插件包"));
            }
            FileSystemResource resource = new FileSystemResource(file);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + file.getFileName().toString() + "\"")
                    .contentLength(Files.size(file))
                    .body(resource);
        } catch (Exception e) {
            log.error("[Plugin] 下载失败 capCode={} version={}", capCode, version, e);
            return ResponseEntity.status(500).body(ApiResult.fail(1, "下载失败: " + e.getMessage()));
        }
    }

    /** 历史版本：列出该能力码下所有已落盘包，active 标记当前上架版本。 */
    @GetMapping("/{capCode}/versions")
    public ApiResult<List<PluginVersionVO>> versions(@PathVariable String capCode) {
        return ApiResult.success(pluginService.listVersions(capCode));
    }

    /** 回滚：把某个已存版本设为市场目录当前上架版本。 */
    @PutMapping("/{capCode}/active")
    public ApiResult<?> active(@PathVariable String capCode, @RequestParam String version) {
        try {
            pluginService.switchActiveVersion(capCode, version);
            return ApiResult.success();
        } catch (IllegalArgumentException e) {
            return ApiResult.fail(1, e.getMessage());
        } catch (Exception e) {
            log.error("[Plugin] 切换上架版本失败 capCode={} version={}", capCode, version, e);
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

    @DeleteMapping("/{id}")
    public ApiResult<?> delete(@PathVariable Long id) {
        try {
            pluginService.deleteCatalog(id);
            return ApiResult.success();
        } catch (Exception e) {
            log.error("[Plugin] 删除失败 id={}", id, e);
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
                    "插件源 registry 基址（npm registry 风格取包）");
        }
        if (req.getStoragePath() != null && !req.getStoragePath().isEmpty()) {
            settingService.save(PluginSettingService.KEY_STORAGE_PATH, req.getStoragePath(),
                    "插件本地存储根目录");
        }
        return ApiResult.success(settingService.getSettings());
    }
}
