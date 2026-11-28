package com.dsh.manager.service.feedback;

/**
 * 反馈模块的接口路径常量（唯一权威源）。
 *
 * <p><b>为什么要有这层</b>：反馈接口被三端同时消费——管控端前端（axios baseURL 已含 {@code /api}，
 * 因此用相对路径 {@code /v1/client/feedback}）、桌面客户端 Rust（直连，需完整路径
 * {@code /api/v1/client/feedback}）、以及服务端自己拼装的附件下载 URL。此前这些路径
 * 以字面量散落在多处（Controller 注解、两个 Service、前端 api 层、Rust cloud.rs），
 * 任何一端改前缀都会静默失配，且无法被编译期发现。
 *
 * <p><b>Spring 映射的两套形态</b>（务必区分，否则路径会被拼两次）：
 * <ul>
 *   <li>{@link #BASE} —— 类级 {@code @RequestMapping} 用的根前缀，已含 {@code /api}；</li>
 *   <li>其余 {@code *_PATH} 常量 —— 方法级注解用的<b>相对片段</b>（如 {@code /submit}），
 *       Spring 会拼在类级前缀之后；</li>
 *   <li>{@link #CLIENT_BASE} 及其派生 —— 给「需要完整绝对路径」的场景用
 *       （服务端拼附件 URL、Rust 客户端直连），与 Spring 映射无关。</li>
 * </ul>
 *
 * <p><b>约定</b>：
 * <ul>
 *   <li>服务端侧一律引用这里的常量，不再出现路径字面量；</li>
 *   <li>前端与 Rust 各自在自己的语言里定义同值常量，由跨端契约测试校验三方一致，
 *       避免「一端改了另一端没改」的漂移；</li>
 *   <li>路径变更属于破坏性变更，需同步改三端 + 契约测试 + 通知存量客户端升级。</li>
 * </ul>
 */
public final class FeedbackApiPaths {

    /** 反馈模块根前缀（Spring 类级 {@code @RequestMapping} 用，已含 {@code /api}）。 */
    public static final String BASE = "/api/v1/client/feedback";

    /** 反馈模块根路径（需要完整绝对路径时用，与 BASE 同值）。 */
    public static final String CLIENT_BASE = BASE;

    // ---------------------------------------------------------------- 方法级相对片段
    // 这些会拼在类级 BASE 之后，务必不要再带 /api 或 BASE 前缀。

    /** 提交反馈。 */
    public static final String SUBMIT_PATH = "/submit";
    /** 我的反馈列表。 */
    public static final String LIST_PATH = "/list";
    /** 反馈详情（{id}）。 */
    public static final String DETAIL_PATH = "/detail/{id}";
    /** 反馈统计概览。 */
    public static final String SUMMARY_PATH = "/summary";
    /** 反馈状态流转（{id}）。 */
    public static final String STATUS_PATH = "/status/{id}";
    /** 管理员回复（{id}）。 */
    public static final String REPLY_PATH = "/reply/{id}";
    /** 用户追评（{id}）。 */
    public static final String FOLLOWUP_PATH = "/followup/{id}";
    /** 回复流水分页。 */
    public static final String REPLY_FLOW_PATH = "/reply-flow";
    /** 按用户聚合的反馈列表。 */
    public static final String USERS_PATH = "/users";
    /** 单用户会话时间线。 */
    public static final String USER_TIMELINE_PATH = "/user-timeline";
    /** 附件上传（{feedbackId}）。 */
    public static final String ATTACHMENT_UPLOAD_PATH = "/attachment/upload/{feedbackId}";
    /** 附件下载（{id}）。 */
    public static final String ATTACHMENT_DOWNLOAD_PATH = "/attachment/{id}";

    // ---------------------------------------------------------------- 完整绝对路径
    // 给「需要自己拼完整路径」的场景用（服务端拼 URL、Rust 直连）。

    /** 提交反馈（完整路径）。 */
    public static final String SUBMIT = CLIENT_BASE + SUBMIT_PATH;
    /** 我的反馈列表（完整路径）。 */
    public static final String LIST = CLIENT_BASE + LIST_PATH;
    /** 反馈详情（完整路径，{id}）。 */
    public static final String DETAIL = CLIENT_BASE + DETAIL_PATH;
    /** 反馈统计概览（完整路径）。 */
    public static final String SUMMARY = CLIENT_BASE + SUMMARY_PATH;
    /** 反馈状态流转（完整路径，{id}）。 */
    public static final String STATUS = CLIENT_BASE + STATUS_PATH;
    /** 管理员回复（完整路径，{id}）。 */
    public static final String REPLY = CLIENT_BASE + REPLY_PATH;
    /** 用户追评（完整路径，{id}）。 */
    public static final String FOLLOWUP = CLIENT_BASE + FOLLOWUP_PATH;
    /** 回复流水分页（完整路径）。 */
    public static final String REPLY_FLOW = CLIENT_BASE + REPLY_FLOW_PATH;
    /** 按用户聚合的反馈列表（完整路径）。 */
    public static final String USERS = CLIENT_BASE + USERS_PATH;
    /** 单用户会话时间线（完整路径）。 */
    public static final String USER_TIMELINE = CLIENT_BASE + USER_TIMELINE_PATH;
    /** 附件上传（完整路径，{feedbackId}）。 */
    public static final String ATTACHMENT_UPLOAD = CLIENT_BASE + ATTACHMENT_UPLOAD_PATH;
    /** 附件下载（完整路径，{id}）。 */
    public static final String ATTACHMENT_DOWNLOAD = CLIENT_BASE + ATTACHMENT_DOWNLOAD_PATH;

    /** 附件下载 URL 前缀（不含尾部斜杠），供拼接具体附件 id。 */
    public static final String ATTACHMENT_URL_PREFIX = CLIENT_BASE + "/attachment/";

    private FeedbackApiPaths() {
    }

    /** 拼出单个附件的完整下载 URL（含 {@code /api} 前缀，可直接给客户端使用）。 */
    public static String attachmentUrl(Long attachmentId) {
        return ATTACHMENT_URL_PREFIX + attachmentId;
    }
}
