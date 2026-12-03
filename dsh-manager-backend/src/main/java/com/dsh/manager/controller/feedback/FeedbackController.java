package com.dsh.manager.controller.feedback;

import com.dsh.manager.common.ApiResult;
import com.dsh.manager.common.ContentDispositionUtils;
import com.dsh.manager.common.IpUtils;
import com.dsh.manager.domain.dto.FeedbackQueryCondition;
import com.dsh.manager.domain.dto.FeedbackReplyRequest;
import com.dsh.manager.domain.dto.FeedbackStatusUpdateRequest;
import com.dsh.manager.domain.dto.FeedbackSubmitRequest;
import com.dsh.manager.domain.dto.PageResult;
import com.dsh.manager.domain.enums.FeedbackSource;
import com.dsh.manager.domain.vo.FeedbackReplyRowVO;
import com.dsh.manager.domain.vo.FeedbackReplyVO;
import com.dsh.manager.domain.vo.FeedbackSubmitVO;
import com.dsh.manager.domain.vo.FeedbackTimelineMessageVO;
import com.dsh.manager.domain.vo.FeedbackUserVO;
import com.dsh.manager.domain.vo.FeedbackSummaryVO;
import com.dsh.manager.domain.vo.FeedbackVO;
import com.dsh.manager.service.auth.AccessGuard;
import com.dsh.manager.service.auth.IdentityOverride;
import com.dsh.manager.service.auth.OidcPrincipal;
import com.dsh.manager.service.auth.Permission;
import com.dsh.manager.service.feedback.FeedbackAttachmentService;
import com.dsh.manager.service.feedback.FeedbackApiPaths;
import com.dsh.manager.service.feedback.FeedbackService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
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
import com.dsh.manager.common.annotation.ReadOnlyApi;

/**
 * 【用户反馈】反馈提交、查询、详情、回复、状态流转与统计接口。
 *
 * <p>提交接口幂等（{@code fingerprint}）＋限流；IP 取 {@code X-Forwarded-For} 首段
 * （前端集群经 Nginx 反代），解析失败不影响提交。
 *
 * <p>数据可见性按权限分层：
 * <ul>
 *   <li>持有 {@code feedback:manage}（管控端管理员）：可提交、查看全部、回复、流转状态；</li>
 *   <li>普通登录用户（含桌面客户端）：可提交、查看自己提交的反馈、对自己的反馈追评；
 *       不能流转状态、不能回复他人反馈。</li>
 * </ul>
 * 隔离条件由服务端从 token 注入（{@code ownerSub}），前端传参无法绕过；
 * 身份字段一律以 OIDC token 为准（{@link IdentityOverride}），客户端伪造 userId/userName 不生效。
 */
@RestController
@RequestMapping(FeedbackApiPaths.BASE)
@RequiredArgsConstructor
public class FeedbackController {

    private final FeedbackService feedbackService;
    private final FeedbackAttachmentService feedbackAttachmentService;
    private final AccessGuard accessGuard;

    /**
     * 当前用户的隔离 sub：管理员返回 null（看全部），普通用户返回自己的 sub（只看自己）。
     * 每次强制写入查询条件，忽略请求体同名字段。
     */
    private String viewerSub() {
        OidcPrincipal principal = accessGuard.current();
        return principal.hasPermission(Permission.FEEDBACK_MANAGE) ? null : principal.stableId();
    }

    private FeedbackQueryCondition scoped(FeedbackQueryCondition cond) {
        FeedbackQueryCondition effective = cond == null ? new FeedbackQueryCondition() : cond;
        effective.setOwnerSub(viewerSub());
        return effective;
    }

    /**
     * 提交反馈（评分必填，其余选填；重复提交返回原记录）。
     *
     * <p>任何已登录用户均可提交（桌面客户端不再被 feedback:manage 挡住）。
     * 来源由服务端按调用端判定：管控端 token → WEB，其它（桌面客户端）→ CLIENT，
     * 忽略请求体 source 防止客户端伪造来源。
     */
    @PostMapping(FeedbackApiPaths.SUBMIT_PATH)
    public ApiResult<FeedbackSubmitVO> submit(@Valid @RequestBody FeedbackSubmitRequest req,
                                              HttpServletRequest request) {
        OidcPrincipal principal = accessGuard.current();
        // 身份一律以 OIDC token 为准，客户端传的 userId/userName 不参与落库
        IdentityOverride.apply(req, FeedbackSubmitRequest::setUserId, FeedbackSubmitRequest::setUserName);
        req.setSource(accessGuard.isConsoleClient(principal)
                ? FeedbackSource.WEB.name() : FeedbackSource.CLIENT.name());
        return ApiResult.success(feedbackService.submit(req, IpUtils.resolveClientIp(request)));
    }

    /** 反馈列表（普通用户只看自己的，管理员看全部）。 */
    @ReadOnlyApi
    @PostMapping(FeedbackApiPaths.LIST_PATH)
    public ApiResult<PageResult<FeedbackVO>> list(@RequestBody(required = false) FeedbackQueryCondition cond) {
        return ApiResult.success(feedbackService.list(scoped(cond)));
    }

    /** 反馈详情（普通用户只能看自己的记录，带聊天记录）。 */
    @ReadOnlyApi
    @PostMapping(FeedbackApiPaths.DETAIL_PATH)
    public ApiResult<FeedbackVO> detail(@PathVariable Long id) {
        OidcPrincipal principal = accessGuard.current();
        boolean manager = principal.hasPermission(Permission.FEEDBACK_MANAGE);
        return ApiResult.success(feedbackService.detail(id, manager ? null : principal.stableId()));
    }

    /** 统计概览（统计范围与列表筛选条件一致，同样按用户隔离）。 */
    @ReadOnlyApi
    @PostMapping(FeedbackApiPaths.SUMMARY_PATH)
    public ApiResult<FeedbackSummaryVO> summary(@RequestBody(required = false) FeedbackQueryCondition cond) {
        return ApiResult.success(feedbackService.summary(scoped(cond)));
    }

    /** 处理状态流转（有限状态机，见 FeedbackStatus）。仅管控端管理员可用。 */
    @PostMapping(FeedbackApiPaths.STATUS_PATH)
    public ApiResult<FeedbackVO> updateStatus(@PathVariable Long id,
                                              @Valid @RequestBody FeedbackStatusUpdateRequest req) {
        accessGuard.require(Permission.FEEDBACK_MANAGE);
        return ApiResult.success(feedbackService.updateStatus(id, req.getStatus()));
    }

    /**
     * 管理员回复（真实反馈内容）：写 ADMIN 消息，PENDING 自动转 PROCESSING。
     * 仅管控端管理员可用。
     */
    @PostMapping(FeedbackApiPaths.REPLY_PATH)
    public ApiResult<FeedbackReplyVO> reply(@PathVariable Long id,
                                            @Valid @RequestBody FeedbackReplyRequest req) {
        OidcPrincipal principal = accessGuard.require(Permission.FEEDBACK_MANAGE);
        return ApiResult.success(feedbackService.replyByAdmin(
                id, req.getContent(), principal.stableId(), principal.operatorName()));
    }

    /**
     * 回复流水（反馈会话页 tab1）：一条对话消息一行，带所属反馈摘要。
     * 筛选条件与反馈列表共用；按权限隔离（管理员看全部，普通用户看自己）。
     */
    @ReadOnlyApi
    @PostMapping(FeedbackApiPaths.REPLY_FLOW_PATH)
    public ApiResult<PageResult<FeedbackReplyRowVO>> replyFlow(
            @RequestBody(required = false) FeedbackQueryCondition cond) {
        return ApiResult.success(feedbackService.replyFlow(scoped(cond)));
    }

    /**
     * 用户聚合列表（反馈会话页 tab2 左侧）：按 user_id 分组，带反馈数/回复数/最近互动。
     * 仅管控端管理员可用——普通用户无「按用户聚合」视角，也不能看到他人的用户维度汇总。
     */
    @ReadOnlyApi
    @PostMapping(FeedbackApiPaths.USERS_PATH)
    public ApiResult<PageResult<FeedbackUserVO>> users(
            @RequestBody(required = false) FeedbackQueryCondition cond) {
        accessGuard.require(Permission.FEEDBACK_MANAGE);
        return ApiResult.success(feedbackService.listUsers(scoped(cond)));
    }

    /**
     * 单用户会话时间线（反馈会话页 tab2 右侧）：跨该用户全部反馈合并成聊天记录。
     * 仅管理员可用；时间段/评分等筛选不参与时间线（时间线是该用户的完整历史上下文）。
     */
    @ReadOnlyApi
    @PostMapping(FeedbackApiPaths.USER_TIMELINE_PATH)
    public ApiResult<List<FeedbackTimelineMessageVO>> userTimeline(@RequestParam String userId) {
        accessGuard.require(Permission.FEEDBACK_MANAGE);
        return ApiResult.success(feedbackService.userTimeline(userId));
    }

    /**
     * 上传截图附件：任何登录用户可为自己的反馈传图（归属在 Service 校验），
     * 管理员可为任意反馈传图。单反馈最多 3 张、单图≤5MB。
     */
    @PostMapping(FeedbackApiPaths.ATTACHMENT_UPLOAD_PATH)
    public ApiResult<?> uploadAttachment(@PathVariable Long feedbackId,
                                         @RequestParam("file") MultipartFile file) {
        OidcPrincipal principal = accessGuard.current();
        boolean manager = principal.hasPermission(Permission.FEEDBACK_MANAGE);
        return ApiResult.success(feedbackAttachmentService.upload(
                feedbackId, file, manager ? null : principal.stableId()));
    }

    /**
     * 下载截图附件：管理员可下全部，普通用户只能下自己反馈的附件。
     * 返回文件流；文件名/MIME 由附件元信息填充。
     */
    @GetMapping(FeedbackApiPaths.ATTACHMENT_DOWNLOAD_PATH)
    public ResponseEntity<?> downloadAttachment(@PathVariable Long id) {
        try {
            OidcPrincipal principal = accessGuard.current();
            boolean manager = principal.hasPermission(Permission.FEEDBACK_MANAGE);
            com.dsh.manager.domain.entity.FeedbackAttachment meta = feedbackAttachmentService.requireMeta(id);
            // requireFile 内部再做一次归属+存在校验，避免无权用户通过元信息探测
            Path file = feedbackAttachmentService.requireFile(id, manager ? null : principal.stableId());
            String fileName = meta.getFileName();
            MediaType mediaType = safeMediaType(meta.getContentType());
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    // 文件名可能是中文（用户上传的原始名），必须走 RFC 5987 编码，
                    // 否则 Tomcat 按 ISO-8859-1 写头会抛异常并丢弃整个 Content-Disposition
                    .header(HttpHeaders.CONTENT_DISPOSITION, ContentDispositionUtils.inline(fileName))
                    .contentLength(Files.size(file))
                    .body(new FileSystemResource(file));
        } catch (RuntimeException e) {
            return ResponseEntity.status(404).body(ApiResult.fail(404, e.getMessage()));
        } catch (java.io.IOException e) {
            return ResponseEntity.status(500).body(ApiResult.fail(500, "附件读取失败"));
        }
    }

    private MediaType safeMediaType(String contentType) {
        try {
            return contentType == null || contentType.isBlank()
                    ? MediaType.APPLICATION_OCTET_STREAM
                    : MediaType.parseMediaType(contentType);
        } catch (Exception e) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }

    /**
     * 用户追评：写 USER 消息，DONE 自动重开为 PROCESSING。
     * 归属校验在 Service 内按 viewerSub 强制，前端无法追评他人反馈。
     */
    @PostMapping(FeedbackApiPaths.FOLLOWUP_PATH)
    public ApiResult<FeedbackReplyVO> followup(@PathVariable Long id,
                                               @Valid @RequestBody FeedbackReplyRequest req) {
        OidcPrincipal principal = accessGuard.current();
        return ApiResult.success(feedbackService.replyByUser(
                id, req.getContent(), principal.stableId(), principal.operatorName()));
    }
}
