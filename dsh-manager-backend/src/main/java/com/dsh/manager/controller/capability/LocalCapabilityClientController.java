package com.dsh.manager.controller.capability;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.ContentDispositionUtils;
import com.dsh.manager.domain.vo.LocalCapabilityVO;
import com.dsh.manager.service.auth.AuthContext;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.local.LocalCapabilityService;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 客户端本地插件/技能接口。
 *
 * <p>路径前缀 {@code /api/v1/capability/local}——刻意放在客户端已有的
 * {@code /api/v1/capability} 白名单前缀下，桌面端的 cloud 请求通道才放行。
 *
 * <p>身份一律取 token（{@link AuthContext}），客户端自报的 clientId 只用于
 * 「共享给这台机器」的匹配，不能用来冒充上传者。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/capability/local")
@RequiredArgsConstructor
public class LocalCapabilityClientController {

    private final LocalCapabilityService service;

    /** 上传登记：默认开启，客户端关掉上传开关后不会再调这里。 */
    @PostMapping("/upload")
    public ApiResult<LocalCapabilityVO> upload(@RequestParam("file") MultipartFile file,
                                               @RequestParam("capType") String capType,
                                               @RequestParam("name") String name,
                                               @RequestParam(value = "version", required = false) String version,
                                               @RequestParam(value = "description", required = false) String description,
                                               @RequestParam(value = "clientId", required = false) String clientId) {
        OidcPrincipal principal = AuthContext.require();
        return ApiResult.success(service.upload(capType, name, version, description, clientId, principal, file));
    }

    /** 共享给我 + 我自己上传的清单（客户端「本地能力」页）。 */
    @GetMapping("/available")
    public ApiResult<List<LocalCapabilityVO>> available(
            @RequestParam(value = "clientId", required = false) String clientId,
            @RequestParam(value = "profile", required = false) String profile,
            @RequestParam(value = "workspace", required = false) String workspace) {
        return ApiResult.success(service.listAvailable(AuthContext.require(), clientId, profile, workspace));
    }

    /** 我的上传统计（用于客户端提示「已上传 N 个」）。 */
    @GetMapping("/mine")
    public ApiResult<List<LocalCapabilityVO>> mine() {
        return ApiResult.success(service.listMine(AuthContext.require()));
    }

    /** 下载安装包：本人或共享命中才允许。 */
    @GetMapping("/{capUid}/download")
    public ResponseEntity<?> download(@PathVariable String capUid,
                                      @RequestParam(value = "clientId", required = false) String clientId,
                                      @RequestParam(value = "profile", required = false) String profile,
                                      @RequestParam(value = "workspace", required = false) String workspace) {
        try {
            Path file = service.resolveForDownload(capUid, AuthContext.require(), clientId, profile, workspace);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            ContentDispositionUtils.attachment(file.getFileName().toString()))
                    .contentLength(Files.size(file))
                    .body(new FileSystemResource(file));
        } catch (com.dsh.manager.exception.BizException e) {
            throw e;
        } catch (Exception e) {
            log.error("[LocalCap] 下载失败 capUid={}", capUid, e);
            return ResponseEntity.status(500).body(ApiResult.fail(1, "下载失败: " + e.getMessage()));
        }
    }

    /** 删除自己上传的本地能力（含管控端存储的包）。 */
    @DeleteMapping("/{capUid}")
    public ApiResult<Void> delete(@PathVariable String capUid) {
        service.delete(capUid, AuthContext.require(), false);
        return ApiResult.success();
    }
}
