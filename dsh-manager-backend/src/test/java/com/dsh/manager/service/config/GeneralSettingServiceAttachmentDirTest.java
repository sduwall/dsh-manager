package com.dsh.manager.service.config;

import com.dsh.manager.config.GeneralSettingProperties;
import com.dsh.manager.domain.entity.DictItem;
import com.dsh.manager.repository.DictHisMapper;
import com.dsh.manager.repository.DictMapper;
import com.dsh.manager.repository.DictVersionMapper;
import com.dsh.manager.service.feedback.FeedbackAttachmentSettings;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 通用配置写入口的反馈附件存储路径校验：这一项直接决定上传的截图写到磁盘哪个位置，
 * 必须拦住 {@code ../} 这类路径穿越片段（否则误配一次就能写到工作目录之外的系统位置）；
 * 相对路径、绝对路径（多集群挂共享存储要用）与空值（回退启动配置）照常保存。
 *
 * <p>不依赖 DB / Redis：用 mock 造一份只有 feedbackAttachmentDir 一行的快照。
 */
class GeneralSettingServiceAttachmentDirTest {

    private GeneralSettingService serviceWithAttachmentRow(PlatformTransactionManager tx) {
        DictMapper dictMapper = mock(DictMapper.class);
        DictVersionMapper versionMapper = mock(DictVersionMapper.class);
        DictHisMapper hisMapper = mock(DictHisMapper.class);
        GeneralSettingRedisSupport redis = mock(GeneralSettingRedisSupport.class);

        DictItem row = new DictItem();
        row.setId(1L);
        row.setDictTypeCode(FeedbackAttachmentSettings.SETTING_KEY);
        row.setDictTypeName(FeedbackAttachmentSettings.BLOCK);
        row.setDictValue(FeedbackAttachmentSettings.DEFAULT_VALUE);
        row.setDeleted(0);
        when(dictMapper.selectList(any())).thenReturn(List.of(row));

        GeneralSettingProperties props = new GeneralSettingProperties();
        props.setSnapshotPath("target/general-setting-attachment-dir-test.json");
        GeneralSettingService service = new GeneralSettingService(
                dictMapper, versionMapper, hisMapper, props, redis, tx);
        service.refreshFull();
        return service;
    }

    @Test
    void saveRejectsPathTraversal() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        GeneralSettingService service = serviceWithAttachmentRow(tx);

        for (String bad : List.of("../etc", "data/../../etc", "/mnt/../etc", "data/..")) {
            IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                    () -> service.save(Map.of(FeedbackAttachmentSettings.SETTING_KEY, bad)));
            assertTrue(ex.getMessage().contains("路径穿越"),
                    "应当拒绝路径穿越片段: " + bad);
        }
    }

    @Test
    void saveRejectsConsecutiveSeparator() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        GeneralSettingService service = serviceWithAttachmentRow(tx);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.save(Map.of(FeedbackAttachmentSettings.SETTING_KEY, "/mnt//shared/attach")));
        assertTrue(ex.getMessage().contains("连续分隔符"));
    }

    @Test
    void saveAcceptsRelativeAbsoluteAndEmptyValue() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(mock(TransactionStatus.class));
        GeneralSettingService service = serviceWithAttachmentRow(tx);

        // 相对路径：单实例本地部署
        assertDoesNotThrow(() -> service.save(
                Map.of(FeedbackAttachmentSettings.SETTING_KEY, "./data/feedback-attachments")));
        // 绝对路径：多集群挂共享存储
        assertDoesNotThrow(() -> service.save(
                Map.of(FeedbackAttachmentSettings.SETTING_KEY, "/mnt/shared/feedback-attachments")));
        // 空值：回退启动配置
        assertDoesNotThrow(() -> service.save(Map.of(FeedbackAttachmentSettings.SETTING_KEY, "")));
    }
}
