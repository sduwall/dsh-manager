package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/** 反馈截图附件展示对象（url 为管控端/客户端可下载的绝对接口路径）。 */
@Data
public class FeedbackAttachmentVO {

    private Long id;

    private Long feedbackId;

    private String fileName;

    private String contentType;

    private Long fileSize;

    /**
     * 下载接口绝对路径（含 /api 前缀），由 {@link com.dsh.manager.service.feedback.FeedbackApiPaths#attachmentUrl(Long)}
     * 拼装：形如 {@code /api/v1/client/feedback/attachment/{id}}。
     *
     * <p>客户端 Rust 可直接用该路径发请求；管控端前端带 axios baseURL（{@code /api}），
     * 需去掉 {@code /api} 前缀或改用附件 id 自行拼路径，否则会变成 {@code /api/api/...}。
     */
    private String url;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;
}
