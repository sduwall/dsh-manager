package com.dsh.manager.controller.release;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.ContentDispositionUtils;
import com.dsh.manager.domain.entity.AppPackage;
import com.dsh.manager.domain.entity.AppPackageDownloadLog;
import com.dsh.manager.domain.vo.AppPackageVO;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.release.AppPackageService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import com.dsh.manager.common.annotation.ReadOnlyApi;

/**
 * 客户端安装包分发接口。
 *
 * <p>挂在 {@code /api/v1/client/} 前缀下，由 AuthFilter 校验 OIDC access_token
 * 并写入真实用户上下文。端点：
 * <ul>
 *   <li>POST /upload — 管控端按 version + os + arch 上传安装包（同组合覆盖），记录上传人</li>
 *   <li>POST /list — 管理列表（全状态）</li>
 *   <li>POST /latest — 客户端更新检查，返回该平台最新已发布包，无包时 data 为 null</li>
 *   <li>GET  /download/{id} — 客户端流式下载，同时按真实用户追加一条下载记录</li>
 *   <li>POST /download-logs — 管控端查看最近下载记录</li>
 *   <li>POST /publish/{id}、/offline/{id}、/delete/{id} — 状态管理与删除</li>
 * </ul>
 *
 * <p>列表 / 更新检查 / 下载 / 下载记录对所有已登录用户开放；上传与状态管理需
 * {@code release:package:manage}。
 *
 * <p>与插件分发（/api/v1/plugin）刻意分开：这里的文件是可执行安装程序，
 * 后缀、摘要、生命周期与插件 tarball 完全不同。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/client/app-package")
@RequiredArgsConstructor
public class AppPackageController {

    private static final int MAX_USER_AGENT = 512;
    private static final int MAX_MESSAGE_ID = 64;

    private final AppPackageService appPackageService;
    private final AccessGuard accessGuard;

    @PostMapping("/upload")
    public ApiResult<AppPackageVO> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam("version") String version,
            @RequestParam("os") String os,
            @RequestParam(value = "arch", required = false, defaultValue = "") String arch,
            @RequestParam(value = "notes", required = false) String notes,
            @RequestParam(value = "mandatory", required = false, defaultValue = "false") boolean mandatory,
            @RequestParam(value = "publishNow", required = false, defaultValue = "false") boolean publishNow) {
        accessGuard.require(Permission.RELEASE_PACKAGE_MANAGE);
        try {
            if (file == null || file.isEmpty()) {
                return ApiResult.fail(1, "上传文件为空");
            }
            // 旧的硬编码操作人已移除：create_by 存 OIDC sub，create_by_name 存展示名。
            OidcPrincipal principal = AuthContext.require();
            AppPackageVO vo = appPackageService.upload(version, os, arch, file.getOriginalFilename(),
                    file.getInputStream(), file.getSize(), notes, mandatory, publishNow,
                    principal.stableId(), principal.operatorName());
            return ApiResult.success(vo);
        } catch (IllegalArgumentException e) {
            return ApiResult.fail(1, e.getMessage());
        } catch (Exception e) {
            log.error("[AppPackage] 上传失败 version={} os={} arch={}", version, os, arch, e);
            return ApiResult.fail(1, "上传失败: " + e.getMessage());
        }
    }

    @ReadOnlyApi
    @PostMapping("/list")
    public ApiResult<List<AppPackageVO>> list() {
        return ApiResult.success(appPackageService.list());
    }

    /** 客户端更新检查。无匹配包返回 data=null，客户端须用容忍空 data 的封装读取。 */
    @ReadOnlyApi
    @PostMapping("/latest")
    public ApiResult<AppPackageVO> latest(@RequestBody(required = false) Map<String, String> body) {
        Map<String, String> req = body == null ? Map.of() : body;
        return ApiResult.success(appPackageService.latest(req.get("os"), req.get("arch")));
    }

    @GetMapping("/download/{id}")
    public ResponseEntity<?> download(@PathVariable Long id, HttpServletRequest request) {
        try {
            AppPackage pkg = appPackageService.requireDownloadable(id);
            Path file = java.nio.file.Paths.get(pkg.getStoragePath());
            appPackageService.recordDownload(buildDownloadLog(pkg, request));
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            ContentDispositionUtils.attachment(file.getFileName().toString()))
                    .contentLength(Files.size(file))
                    .body(new FileSystemResource(file));
        } catch (Exception e) {
            log.warn("[AppPackage] 下载失败 id={} reason={}", id, e.getMessage());
            return ResponseEntity.status(404).body(ApiResult.fail(404, e.getMessage()));
        }
    }

    /** 管控端下载记录：默认最近 100 条，服务端硬上限 500。 */
    @ReadOnlyApi
    @PostMapping("/download-logs")
    public ApiResult<List<AppPackageDownloadLog>> downloadLogs(
            @RequestBody(required = false) Map<String, Object> body) {
        int limit = 100;
        if (body != null && body.get("limit") instanceof Number n) {
            limit = n.intValue();
        }
        return ApiResult.success(appPackageService.listDownloadLogs(limit));
    }

    @PostMapping("/publish/{id}")
    public ApiResult<AppPackageVO> publish(@PathVariable Long id) {
        return changeStatus(id, AppPackageService.PUBLISHED);
    }

    @PostMapping("/offline/{id}")
    public ApiResult<AppPackageVO> offline(@PathVariable Long id) {
        return changeStatus(id, AppPackageService.OFFLINE);
    }

    @PostMapping("/delete/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        accessGuard.require(Permission.RELEASE_PACKAGE_MANAGE);
        try {
            appPackageService.delete(id);
            return ApiResult.success();
        } catch (Exception e) {
            log.error("[AppPackage] 删除失败 id={}", id, e);
            return ApiResult.fail(1, "删除失败: " + e.getMessage());
        }
    }

    private ApiResult<AppPackageVO> changeStatus(Long id, String status) {
        accessGuard.require(Permission.RELEASE_PACKAGE_MANAGE);
        try {
            return ApiResult.success(appPackageService.setStatus(id, status));
        } catch (IllegalArgumentException e) {
            return ApiResult.fail(1, e.getMessage());
        }
    }

    /** 下载记录的用户信息只来自已验签的 OIDC Principal，不信任请求体里的自报身份。 */
    private AppPackageDownloadLog buildDownloadLog(AppPackage pkg, HttpServletRequest request) {
        OidcPrincipal principal = AuthContext.require();
        AppPackageDownloadLog entry = new AppPackageDownloadLog();
        entry.setPackageId(pkg.getId());
        entry.setVersion(pkg.getVersion());
        entry.setOs(pkg.getOs());
        entry.setArch(pkg.getArch());
        entry.setFileName(pkg.getFileName());
        entry.setUserSub(principal.stableId());
        entry.setUserName(principal.operatorName());
        entry.setClientId(principal.clientId());
        entry.setClientIp(clientIp(request));
        entry.setUserAgent(truncate(request.getHeader(HttpHeaders.USER_AGENT), MAX_USER_AGENT));
        // 客户端可用 X-Download-Id 提供幂等键，避免断点续传/重试时重复计数。
        String messageId = truncate(request.getHeader("X-Download-Id"), MAX_MESSAGE_ID);
        entry.setMessageId(messageId == null || messageId.isBlank() ? null : messageId);
        return entry;
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = forwarded != null && !forwarded.isBlank()
                ? forwarded.split(",")[0].trim()
                : request.getRemoteAddr();
        return truncate(ip, 64);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
