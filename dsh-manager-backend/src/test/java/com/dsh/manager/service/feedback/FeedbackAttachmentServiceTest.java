package com.dsh.manager.service.feedback;

import com.dsh.manager.domain.entity.Feedback;
import com.dsh.manager.domain.entity.FeedbackAttachment;
import com.dsh.manager.domain.vo.FeedbackAttachmentVO;
import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ParamValidateException;
import com.dsh.manager.repository.FeedbackAttachmentMapper;
import com.dsh.manager.repository.FeedbackMapper;
import com.dsh.manager.service.config.GeneralSettingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * 反馈附件服务单测：图片落盘、MIME 白名单、数量上限、归属隔离、下载 URL、
 * 存储根目录从 tbl_dict 实时读取（改配置后下一次读写即生效）。
 * 用临时目录代替真实存储根，测后清理，不留文件。
 */
@ExtendWith(MockitoExtension.class)
class FeedbackAttachmentServiceTest {

    @Mock
    private FeedbackAttachmentMapper attachmentMapper;
    @Mock
    private FeedbackMapper feedbackMapper;
    @Mock
    private GeneralSettingService generalSettingService;

    private FeedbackAttachmentService service;
    private Path tempDir;

    @BeforeEach
    void setUp() throws Exception {
        service = new FeedbackAttachmentService(attachmentMapper, feedbackMapper, generalSettingService);
        tempDir = Files.createTempDirectory("fb-attach-test");
        // 配置表返回临时目录，等价于运营在管控端把存储路径改成了这个目录。
        // 用 lenient：校验失败的用例会提前抛异常、读不到配置，桩不被使用也不该判失败。
        org.mockito.Mockito.lenient()
                .when(generalSettingService.getRawValue(FeedbackAttachmentSettings.SETTING_KEY))
                .thenReturn(tempDir.toString());
    }

    @AfterEach
    void tearDown() throws Exception {
        try (var walk = Files.walk(tempDir)) {
            walk.sorted((a, b) -> b.getNameCount() - a.getNameCount())
                    .forEach(p -> { try { Files.deleteIfExists(p); } catch (Exception ignored) { } });
        }
    }

    private Feedback ownFeedback() {
        Feedback f = new Feedback();
        f.setId(7L);
        f.setUserId("u-owner");
        return f;
    }

    private MockMultipartFile png(String name, int size) {
        return new MockMultipartFile("file", name, "image/png", new byte[size]);
    }

    @Test
    void upload_合法图片_落盘并落库() {
        when(feedbackMapper.selectById(7L)).thenReturn(ownFeedback());
        when(attachmentMapper.selectByFeedbackId(7L)).thenReturn(new ArrayList<>());
        doAnswer(inv -> {
            FeedbackAttachment a = inv.getArgument(0);
            a.setId(100L);
            a.setCreateTime(java.time.LocalDateTime.now());
            return 1;
        }).when(attachmentMapper).insert(any(FeedbackAttachment.class));

        FeedbackAttachmentVO vo = service.upload(7L, png("shot.png", 1024), "u-owner");

        assertThat(vo.getId()).isEqualTo(100L);
        assertThat(vo.getFeedbackId()).isEqualTo(7L);
        assertThat(vo.getFileName()).isEqualTo("shot.png");
        assertThat(vo.getUrl()).isEqualTo("/api/v1/client/feedback/attachment/100");
        // 文件确实落到磁盘
        long fileCount;
        try (var walk = Files.walk(tempDir)) {
            fileCount = walk.filter(Files::isRegularFile).count();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        assertThat(fileCount).isEqualTo(1);
    }

    @Test
    void upload_非图片MIME_拒绝() {
        when(feedbackMapper.selectById(7L)).thenReturn(ownFeedback());
        MockMultipartFile exe = new MockMultipartFile("file", "bad.exe", "application/octet-stream", new byte[10]);
        assertThatThrownBy(() -> service.upload(7L, exe, "u-owner"))
                .isInstanceOf(ParamValidateException.class);
    }

    @Test
    void upload_超过数量上限_拒绝() {
        when(feedbackMapper.selectById(7L)).thenReturn(ownFeedback());
        List<FeedbackAttachment> three = new ArrayList<>();
        for (int i = 0; i < 3; i++) three.add(new FeedbackAttachment());
        when(attachmentMapper.selectByFeedbackId(7L)).thenReturn(three);
        assertThatThrownBy(() -> service.upload(7L, png("4th.png", 10), "u-owner"))
                .isInstanceOf(ParamValidateException.class);
    }

    @Test
    void upload_非本人反馈_拒绝且不泄露() {
        when(feedbackMapper.selectById(7L)).thenReturn(ownFeedback());
        assertThatThrownBy(() -> service.upload(7L, png("shot.png", 10), "u-other"))
                .isInstanceOf(BizException.class);
    }

    @Test
    void upload_管理员可传任意反馈() {
        when(feedbackMapper.selectById(7L)).thenReturn(ownFeedback());
        when(attachmentMapper.selectByFeedbackId(7L)).thenReturn(new ArrayList<>());
        doAnswer(inv -> {
            FeedbackAttachment a = inv.getArgument(0);
            a.setId(101L);
            return 1;
        }).when(attachmentMapper).insert(any(FeedbackAttachment.class));
        FeedbackAttachmentVO vo = service.upload(7L, png("admin.png", 10), null);
        assertThat(vo.getFeedbackId()).isEqualTo(7L);
    }

    /**
     * 核心行为：存储根目录实时读配置表。运营在管控端改路径后，
     * 不重启服务，下一次上传就应该落到新目录。
     */
    @Test
    void upload_配置改了路径_下次即写入新目录() throws Exception {
        Path newDir = Files.createTempDirectory("fb-attach-new");
        try {
            when(feedbackMapper.selectById(7L)).thenReturn(ownFeedback());
            when(attachmentMapper.selectByFeedbackId(7L)).thenReturn(new ArrayList<>());
            doAnswer(inv -> {
                FeedbackAttachment a = inv.getArgument(0);
                a.setId(102L);
                return 1;
            }).when(attachmentMapper).insert(any(FeedbackAttachment.class));

            // 第一次：写旧目录
            service.upload(7L, png("a.png", 10), "u-owner");
            assertThat(countFiles(tempDir)).isEqualTo(1);

            // 运营在管控端改了配置（模拟 tbl_dict 值变更）
            when(generalSettingService.getRawValue(FeedbackAttachmentSettings.SETTING_KEY))
                    .thenReturn(newDir.toString());

            // 第二次：不重启，直接写新目录
            service.upload(7L, png("b.png", 10), "u-owner");
            assertThat(countFiles(newDir)).isEqualTo(1);
            assertThat(countFiles(tempDir)).isEqualTo(1);
        } finally {
            deleteRecursively(newDir);
        }
    }

    /** 配置表不可用（返回 null）时回退启动配置，附件仍能正常落盘。 */
    @Test
    void upload_配置表缺值_回退启动配置目录() throws Exception {
        when(generalSettingService.getRawValue(FeedbackAttachmentSettings.SETTING_KEY)).thenReturn(null);
        ReflectionTestUtils.setField(service, "fallbackStorageRoot", tempDir.toString());
        when(feedbackMapper.selectById(7L)).thenReturn(ownFeedback());
        when(attachmentMapper.selectByFeedbackId(7L)).thenReturn(new ArrayList<>());
        doAnswer(inv -> {
            FeedbackAttachment a = inv.getArgument(0);
            a.setId(103L);
            return 1;
        }).when(attachmentMapper).insert(any(FeedbackAttachment.class));

        service.upload(7L, png("c.png", 10), "u-owner");
        assertThat(countFiles(tempDir)).isEqualTo(1);
    }

    /** 存储路径被篡改（../）时不得越过配置根目录读文件。 */
    @Test
    void requireFile_路径越界_拒绝读取根目录外文件() throws Exception {
        Path outside = Files.createTempFile(tempDir.getParent(), "fb-outside-", ".txt");
        try {
            FeedbackAttachment attachment = new FeedbackAttachment();
            attachment.setId(200L);
            attachment.setFeedbackId(7L);
            attachment.setStoragePath("../" + outside.getFileName());
            when(attachmentMapper.selectById(200L)).thenReturn(attachment);

            assertThatThrownBy(() -> service.requireFile(200L, null))
                    .isInstanceOf(BizException.class);
            assertThat(outside).exists();
        } finally {
            Files.deleteIfExists(outside);
        }
    }

    private long countFiles(Path dir) throws Exception {
        try (var walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).count();
        }
    }

    private void deleteRecursively(Path dir) throws Exception {
        try (var walk = Files.walk(dir)) {
            walk.sorted((a, b) -> b.getNameCount() - a.getNameCount())
                    .forEach(p -> { try { Files.deleteIfExists(p); } catch (Exception ignored) { } });
        }
    }
}
