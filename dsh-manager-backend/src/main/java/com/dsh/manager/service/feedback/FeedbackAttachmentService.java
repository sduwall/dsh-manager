package com.dsh.manager.service.feedback;

import com.dsh.manager.domain.entity.Feedback;
import com.dsh.manager.domain.entity.FeedbackAttachment;
import com.dsh.manager.domain.vo.FeedbackAttachmentVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.FeedbackAttachmentMapper;
import com.dsh.manager.repository.FeedbackMapper;
import com.dsh.manager.service.config.GeneralSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 反馈截图附件服务：文件本体落磁盘，DB 只存相对路径与元信息。
 *
 * <p><b>存储根目录</b>：实时取自通用配置表 {@code tbl_dict} 的
 * {@link FeedbackAttachmentSettings#SETTING_KEY}，管控端改完即时生效、无需重启，
 * 多集群通过 Redis 广播 + 版本探测收敛到同一值。
 * 启动配置 {@code dsh.feedback.attachment-dir} 仅作降级兜底
 * （配置表不可用 / 该行缺失时使用）。
 *
 * <p>上传受数量（单反馈≤3）与大小（单图≤5MB）双重约束，仅图片 MIME 白名单，
 * 避免上传可执行文件。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FeedbackAttachmentService {

    /** 单图上限 5MB */
    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    /** 单反馈最多 3 张 */
    private static final int MAX_PER_FEEDBACK = 3;
    /** 图片 MIME 白名单 */
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "image/png", "image/jpeg", "image/gif", "image/webp", "image/bmp");
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final FeedbackAttachmentMapper attachmentMapper;
    private final FeedbackMapper feedbackMapper;
    private final GeneralSettingService generalSettingService;

    /** 启动兜底路径：配置表不可用 / 该行缺失时使用。 */
    @Value("${dsh.feedback.attachment-dir:./data/feedback-attachments}")
    private String fallbackStorageRoot;

    /**
     * 当前生效的存储根目录：优先取通用配置表（实时生效），取不到才回退启动配置。
     *
     * <p>每次读写都重新解析，改配置后下一次上传/下载即生效，无需重启。
     * 配置表里存的是「根目录」，DB 里存的是相对路径，两者拼出绝对路径。
     */
    private Path storageRoot() {
        String configured = null;
        try {
            configured = generalSettingService.getRawValue(FeedbackAttachmentSettings.SETTING_KEY);
        } catch (Exception e) {
            log.debug("[FeedbackAttachment] 读取配置表失败，回退启动配置: {}", e.getMessage());
        }
        String root = (configured != null && !configured.isBlank())
                ? configured.trim()
                : fallbackStorageRoot;
        return Paths.get(root).toAbsolutePath().normalize();
    }

    /**
     * 上传附件到指定反馈。校验反馈归属（viewerSub 非空时只能传自己的反馈），
     * 写入磁盘成功后落 DB 记录；数量超限抛 40001。
     *
     * @param feedbackId 反馈 ID
     * @param file       上传文件
     * @param viewerSub  上传者 sub（管理员为 null）
     * @return 附件 VO
     */
    @Transactional(rollbackFor = Exception.class)
    public FeedbackAttachmentVO upload(Long feedbackId, MultipartFile file, String viewerSub) {
        Feedback feedback = feedbackMapper.selectById(feedbackId);
        if (feedback == null) {
            throw new BizException(ErrorCode.FEEDBACK_NOT_FOUND, "反馈不存在: id=" + feedbackId);
        }
        if (viewerSub != null && !viewerSub.equals(feedback.getUserId())) {
            // 不泄露他人反馈是否存在
            throw new BizException(ErrorCode.FEEDBACK_NOT_FOUND, "反馈不存在: id=" + feedbackId);
        }
        if (file == null || file.isEmpty()) {
            throw new ParamValidateException("附件文件为空");
        }
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (!ALLOWED_TYPES.contains(contentType)) {
            throw new ParamValidateException("仅支持 png/jpg/gif/webp/bmp 图片格式");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ParamValidateException("单张图片不能超过 5MB");
        }

        long existing = attachmentMapper.selectByFeedbackId(feedbackId).size();
        if (existing >= MAX_PER_FEEDBACK) {
            throw new ParamValidateException("单条反馈最多上传 3 张图片");
        }

        String ext = extensionOf(contentType);
        String day = LocalDate.now().format(DAY_FMT);
        String relative = day + "/" + UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Path target = storageRoot().resolve(relative);
        try {
            Files.createDirectories(target.getParent());
            writeFile(file, target);
        } catch (IOException e) {
            log.warn("[FeedbackAttachment] 写盘失败 feedbackId={} reason={}", feedbackId, e.getMessage());
            throw new BizException(ErrorCode.INTERNAL_ERROR, "附件保存失败");
        }

        FeedbackAttachment entity = new FeedbackAttachment();
        entity.setFeedbackId(feedbackId);
        entity.setUserId(viewerSub);
        entity.setFileName(safeName(file.getOriginalFilename()));
        entity.setStoragePath(relative);
        entity.setContentType(contentType);
        entity.setFileSize(file.getSize());
        attachmentMapper.insert(entity);

        log.info("[FeedbackAttachment] 上传成功 id={} feedbackId={} size={}", entity.getId(), feedbackId, file.getSize());
        return toVO(entity);
    }

    /**
     * 读取磁盘文件供下载，带归属校验。
     *
     * @param id        附件 ID
     * @param viewerSub 查看者 sub；null=管理员看全部，否则只能下载自己反馈的附件
     */
    public Path requireFile(Long id, String viewerSub) {
        FeedbackAttachment attachment = attachmentMapper.selectById(id);
        if (attachment == null) {
            throw new BizException(ErrorCode.FEEDBACK_ATTACHMENT_NOT_FOUND, "附件不存在: id=" + id);
        }
        if (viewerSub != null) {
            Feedback feedback = feedbackMapper.selectById(attachment.getFeedbackId());
            if (feedback == null || !viewerSub.equals(feedback.getUserId())) {
                throw new BizException(ErrorCode.FEEDBACK_ATTACHMENT_NOT_FOUND, "附件不存在: id=" + id);
            }
        }
        Path root = storageRoot();
        Path file = root.resolve(attachment.getStoragePath()).normalize();
        // DB 里的 storagePath 正常由服务端生成，但仍要防越界：配置根目录变更、
        // 历史脏数据或手工改库都可能让相对路径逃出根目录，进而读到任意本地文件。
        if (!file.startsWith(root)) {
            log.warn("[FeedbackAttachment] 附件路径越界拒绝 id={} path={}", id, attachment.getStoragePath());
            throw new BizException(ErrorCode.FEEDBACK_ATTACHMENT_NOT_FOUND, "附件不存在: id=" + id);
        }
        if (!Files.isRegularFile(file)) {
            throw new BizException(ErrorCode.FEEDBACK_ATTACHMENT_NOT_FOUND, "附件文件已丢失: id=" + id);
        }
        return file;
    }

    /** 读取附件元信息供下载响应填文件名/MIME。 */
    public FeedbackAttachment requireMeta(Long id) {
        FeedbackAttachment attachment = attachmentMapper.selectById(id);
        if (attachment == null) {
            throw new BizException(ErrorCode.FEEDBACK_ATTACHMENT_NOT_FOUND, "附件不存在: id=" + id);
        }
        return attachment;
    }

    /** 批量取某批反馈的附件（详情/列表用，一次查询）。 */
    public List<FeedbackAttachment> selectByFeedbackIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        return attachmentMapper.selectByFeedbackIds(ids);
    }

    /** 单反馈的附件 VO 列表（详情用）。 */
    public List<FeedbackAttachmentVO> listByFeedbackId(Long feedbackId) {
        return attachmentMapper.selectByFeedbackId(feedbackId).stream()
                .map(this::toVO).collect(Collectors.toList());
    }

    private FeedbackAttachmentVO toVO(FeedbackAttachment entity) {
        FeedbackAttachmentVO vo = new FeedbackAttachmentVO();
        vo.setId(entity.getId());
        vo.setFeedbackId(entity.getFeedbackId());
        vo.setFileName(entity.getFileName());
        vo.setContentType(entity.getContentType());
        vo.setFileSize(entity.getFileSize());
        vo.setUrl(FeedbackApiPaths.attachmentUrl(entity.getId()));
        vo.setCreateTime(entity.getCreateTime());
        return vo;
    }

    private void writeFile(MultipartFile file, Path target) throws IOException {
        try (InputStream in = file.getInputStream();
             java.io.OutputStream out = Files.newOutputStream(target,
                     StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
    }

    private String extensionOf(String contentType) {
        return switch (contentType) {
            case "image/jpeg" -> "jpg";
            case "image/gif" -> "gif";
            case "image/webp" -> "webp";
            case "image/bmp" -> "bmp";
            default -> "png";
        };
    }

    private String safeName(String original) {
        if (original == null || original.isBlank()) {
            return "attachment";
        }
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }
}
