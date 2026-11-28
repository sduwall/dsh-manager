package com.dsh.manager.service.feedback;

/**
 * 反馈截图附件存储路径在通用配置表（tbl_dict）中的编码。
 *
 * <p>该配置由管控端「通用配置 → 意见反馈」块维护，改完即时生效、无需重启；
 * 多集群部署时各节点通过 Redis Pub/Sub 广播 + 版本探测收敛到同一个值。
 *
 * <p><b>值语义</b>：附件文件的存放根目录。
 * <ul>
 *   <li>相对路径（如 {@code ./data/feedback-attachments}）以<b>后端进程工作目录</b>为基准，
 *       单实例本地部署适用；</li>
 *   <li>绝对路径（如 {@code /mnt/shared/feedback-attachments}）用于挂载共享存储，
 *       多集群时各节点指向同一份文件，附件才能互相可见；</li>
 *   <li>留空表示回退到启动配置 {@code dsh.feedback.attachment-dir}。</li>
 * </ul>
 *
 * <p><b>变更语义</b>：切换根目录只影响<b>之后</b>的上传（写入新路径）；
 * 已上传附件的相对路径记录在 {@code tbl_feedback_attachment.storage_path}，
 * 下载时按「当前根目录 + 相对路径」解析，因此切换目录后旧附件将无法定位，
 * 需先把旧目录文件迁移到新根目录再切换。这是刻意的设计：避免在配置表里维护
 * 「历史根目录列表」这种易腐化的状态。
 */
public final class FeedbackAttachmentSettings {

    /** 配置项所在块名（tbl_dict.dict_type_name）。 */
    public static final String BLOCK = "意见反馈";

    /** 附件存储根目录配置项（tbl_dict.dict_type_code）。 */
    public static final String SETTING_KEY = "feedbackAttachmentDir";

    /** 启动自愈补种时的默认值，与 {@code dsh.feedback.attachment-dir} 的默认值保持一致。 */
    public static final String DEFAULT_VALUE = "./data/feedback-attachments";

    private FeedbackAttachmentSettings() {
    }
}
