package com.dsh.manager.domain.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * POST /v1/track 请求体（Segment 协议 batch 形态）。
 *
 * <p>单次 batch 条数上限由 {@code dsh.track.max-batch-size}（默认 20）控制，
 * 超出直接返回参数错误，SDK 侧须自行切分；服务端无缓冲队列，尖峰由网关限流兜底。
 */
@Data
public class TrackBatchRequest {

    /** 埋点事件数组 */
    @Valid
    @NotEmpty(message = "batch 不能为空")
    private List<TrackEventDTO> batch;
}
