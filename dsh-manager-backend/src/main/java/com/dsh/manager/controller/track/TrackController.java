package com.dsh.manager.controller.track;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.domain.dto.TrackBatchRequest;
import com.dsh.manager.domain.dto.TrackEventDTO;
import com.dsh.manager.domain.vo.TrackConfigResultVO;
import com.dsh.manager.service.auth.IdentityOverride;
import com.dsh.manager.service.track.TrackConfigService;
import com.dsh.manager.service.track.TrackService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 埋点上报与配置拉取接口（多端共用，单接口承载全部事件）。
 *
 * <ul>
 *   <li>{@code POST /api/v1/track} — Segment batch 上报，单批最多 20 条，返回 202</li>
 *   <li>{@code GET  /api/v1/track/config?appId=xxx} — SDK 低频拉取事件开关/采样率/维度白名单</li>
 * </ul>
 *
 * <p>每条事件用 {@code entryKey} 标识事件名（原 event），业务维度统一放进 {@code entryDetail}
 * （原 properties，且必须包含 {@code messageId} 作为幂等键）；新增维度直接往
 * {@code entryDetail} 追加 JSON 字段即可，本接口无需改动。
 */
@RestController
@RequestMapping("/api/v1/track")
@RequiredArgsConstructor
public class TrackController {

    private final TrackService trackService;
    private final TrackConfigService trackConfigService;

    /** 埋点批量上报：接收即落库，返回 202 表示已受理。 */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResult<Void> track(@Valid @RequestBody TrackBatchRequest request, HttpServletRequest httpRequest) {
        // 批量事件逐条覆盖：每条埋点明细都带真实 SSO 用户，供后续按用户维度统计
        request.getBatch().forEach(event -> IdentityOverride.apply(
                event, TrackEventDTO::setUserId, TrackEventDTO::setUserName));
        trackService.report(request, httpRequest);
        return ApiResult.success();
    }

    /** SDK 拉取采集配置，本地缓存后自行判断开关与采样。 */
    @GetMapping("/config")
    public ApiResult<TrackConfigResultVO> config(@RequestParam("appId") String appId) {
        return ApiResult.success(trackConfigService.loadConfig(appId));
    }
}
