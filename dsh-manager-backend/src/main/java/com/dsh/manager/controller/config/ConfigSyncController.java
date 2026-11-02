package com.dsh.manager.controller.config;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.ConfigSyncRequest;
import com.dsh.manager.domain.vo.ConfigSyncVO;
import com.dsh.manager.service.config.ConfigSyncService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 客户端配置云同步接口（C1）。
 *
 * <p>受 {@link com.dsh.manager.service.auth.AuthFilter} 保护（共享 Token），
 * 但 Token 不绑定设备身份，故设备身份由请求体的 {@code clientId/deviceId} 携带，
 * 且 {@code GET} 侧强制 deviceId 匹配以防越权。
 *
 * <p>端点：
 * <ul>
 *   <li>POST /api/v1/client/config/sync — 上传加密配置（仅存密文）</li>
 *   <li>GET  /api/v1/client/config/sync?clientId=&deviceId= — 下载本机最近密文</li>
 * </ul>
 */
@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/client/config")
public class ConfigSyncController {

    private final ConfigSyncService configSyncService;

    @PostMapping("/sync")
    public ApiResult<Void> sync(@Valid @RequestBody ConfigSyncRequest req) {
        configSyncService.sync(req);
        return ApiResult.success();
    }

    @GetMapping("/sync")
    public ApiResult<ConfigSyncVO> getSync(
            @RequestParam("clientId") String clientId,
            @RequestParam("deviceId") String deviceId) {
        ConfigSyncVO vo = configSyncService.getLatest(clientId, deviceId);
        return ApiResult.success(vo);
    }
}
