package com.dsh.manager;

import com.dsh.manager.domain.entity.Feedback;
import com.dsh.manager.domain.entity.FeedbackAttachment;
import com.dsh.manager.domain.vo.FeedbackAttachmentVO;
import com.dsh.manager.repository.FeedbackAttachmentMapper;
import com.dsh.manager.repository.FeedbackMapper;
import com.dsh.manager.service.config.GeneralSettingService;
import com.dsh.manager.service.feedback.FeedbackAttachmentService;
import com.dsh.manager.service.feedback.FeedbackAttachmentSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * 附件存储路径「实时生效」的端到端验证：
 * 模拟运营在管控端改 tbl_dict 里的 feedbackAttachmentDir（配置表返回值变化），
 * 后端不做任何重启，下一次上传/下载就应该落到新目录。
 *
 * <p>这条用例锁住的是需求核心：改了就实时生效，而不是要改 yml 再重启。
 */
@ExtendWith(MockitoExtension.class)
class FeedbackAttachmentDirLiveTest {

    @Mock
    private FeedbackAttachmentMapper attachmentMapper;
    @Mock
    private FeedbackMapper feedbackMapper;
    @Mock
    private GeneralSettingService generalSettingService;

    @Test
    void 配置表改值后无需重启即生效() throws Exception {
        Path dirA = Files.createTempDirectory("fb-live-a");
        Path dirB = Files.createTempDirectory("fb-live-b");
        try {
            FeedbackAttachmentService service = new FeedbackAttachmentService(
                    attachmentMapper, feedbackMapper, generalSettingService);

            Feedback feedback = new Feedback();
            feedback.setId(9L);
            feedback.setUserId("u-live");
            when(feedbackMapper.selectById(9L)).thenReturn(feedback);
            when(attachmentMapper.selectByFeedbackId(9L)).thenReturn(new ArrayList<>());
            doAnswer(inv -> {
                FeedbackAttachment a = inv.getArgument(0);
                a.setId(200L);
                return 1;
            }).when(attachmentMapper).insert(any(FeedbackAttachment.class));

            // 初始：配置表指向 dirA
            when(generalSettingService.getRawValue(FeedbackAttachmentSettings.SETTING_KEY))
                    .thenReturn(dirA.toString());
            FeedbackAttachmentVO first = service.upload(9L,
                    new MockMultipartFile("file", "a.png", "image/png", new byte[16]), "u-live");
            assertThat(first.getUrl()).isEqualTo("/api/v1/client/feedback/attachment/200");
            assertThat(countFiles(dirA)).isEqualTo(1);

            // 运营在管控端改配置：tbl_dict 的值变成 dirB
            when(generalSettingService.getRawValue(FeedbackAttachmentSettings.SETTING_KEY))
                    .thenReturn(dirB.toString());

            // 不重启：下一次上传直接写新目录
            service.upload(9L, new MockMultipartFile("file", "b.png", "image/png", new byte[16]), "u-live");
            assertThat(countFiles(dirB)).isEqualTo(1);
            assertThat(countFiles(dirA)).isEqualTo(1);

            // DB 里存的始终是相对路径，与根目录解耦
            org.mockito.ArgumentCaptor<FeedbackAttachment> captor =
                    org.mockito.ArgumentCaptor.forClass(FeedbackAttachment.class);
            org.mockito.Mockito.verify(attachmentMapper, org.mockito.Mockito.times(2))
                    .insert(captor.capture());
            for (FeedbackAttachment a : captor.getAllValues()) {
                assertThat(a.getStoragePath()).doesNotContain("..");
                assertThat(a.getStoragePath()).matches("\\d{8}/[0-9a-f]{32}\\.png");
            }
        } finally {
            deleteRecursively(dirA);
            deleteRecursively(dirB);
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
