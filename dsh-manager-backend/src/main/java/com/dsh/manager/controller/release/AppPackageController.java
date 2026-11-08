package com.dsh.manager.controller.release;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.vo.AppPackageVO;
import com.dsh.manager.service.release.AppPackageService;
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

/**
 * 客户端安装包分发接口。
 *
 * <p>挂在 {@code /api/v1/client/} 前缀下，直接复用 AuthFilter 的静态 Bearer 鉴权，
 * 无需改动过滤器。端点：
 * <ul>
 *   <li>POST /upload — 管控端按 version + os + arch 上传安装包（同组合覆盖）</li>
 *   <li>POST /list — 管理列表（全状态）</li>
 *   <li>POST /latest — 客户端更新检查，返回该平台最新已发布包，无包时 data 为 null</li>
 *   <li>GET  /download/{id} — 客户端流式下载（FileSystemResource，不整包进内存）</li>
 *   <li>POST /publish/{id}、/offline/{id}、/delete/{id} — 状态管理与删除</li>
 * </ul>
 *
 * <p>与插件分发（/api/v1/plugin）刻意分开：这里的文件是可执行安装程序，
 * 后缀、摘要、生命周期与插件 tarball 完全不同。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/client/app-package")
@RequiredArgsConstructor
public class AppPackageController {

    private final AppPackageService appPackageService;

    @PostMapping("/upload")
    public ApiResult<AppPackageVO> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam("version") String version,
            @RequestParam("os") String os,
            @RequestParam(value = "arch", required = false, defaultValue = "") String arch,
            @RequestParam(value = "notes", required = false) String notes,
            @RequestParam(value = "mandatory", required = false, defaultValue = "false") boolean mandatory,
            @RequestParam(value = "publishNow", required = false, defaultValue = "false") boolean publishNow) {
        try {
            if (file == null || file.isEmpty()) {
                return ApiResult.fail(1, "上传文件为空");
            }
            AppPackageVO vo = appPackageService.upload(version, os, arch, file.getOriginalFilename(),
                    file.getInputStream(), file.getSize(), notes, mandatory, publishNow, "admin");
            return ApiResult.success(vo);
        } catch (IllegalArgumentException e) {
            return ApiResult.fail(1, e.getMessage());
        } catch (Exception e) {
            log.error("[AppPackage] 上传失败 version={} os={} arch={}", version, os, arch, e);
            return ApiResult.fail(1, "上传失败: " + e.getMessage());
        }
    }

    @PostMapping("/list")
    public ApiResult<List<AppPackageVO>> list() {
        return ApiResult.success(appPackageService.list());
    }

    /** 客户端更新检查。无匹配包返回 data=null，客户端须用容忍空 data 的封装读取。 */
    @PostMapping("/latest")
    public ApiResult<AppPackageVO> latest(@RequestBody(required = false) Map<String, String> body) {
        Map<String, String> req = body == null ? Map.of() : body;
        return ApiResult.success(appPackageService.latest(req.get("os"), req.get("arch")));
    }

    @GetMapping("/download/{id}")
    public ResponseEntity<?> download(@PathVariable Long id) {
        try {
            Path file = appPackageService.resolveForDownload(id);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + file.getFileName() + "\"")
                    .contentLength(Files.size(file))
                    .body(new FileSystemResource(file));
        } catch (Exception e) {
            log.warn("[AppPackage] 下载失败 id={} reason={}", id, e.getMessage());
            return ResponseEntity.status(404).body(ApiResult.fail(404, e.getMessage()));
        }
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
        try {
            appPackageService.delete(id);
            return ApiResult.success();
        } catch (Exception e) {
            log.error("[AppPackage] 删除失败 id={}", id, e);
            return ApiResult.fail(1, "删除失败: " + e.getMessage());
        }
    }

    private ApiResult<AppPackageVO> changeStatus(Long id, String status) {
        try {
            return ApiResult.success(appPackageService.setStatus(id, status));
        } catch (IllegalArgumentException e) {
            return ApiResult.fail(1, e.getMessage());
        }
    }
}
