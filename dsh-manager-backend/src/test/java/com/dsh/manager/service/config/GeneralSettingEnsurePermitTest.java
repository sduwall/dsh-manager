package com.dsh.manager.service.config;

import com.dsh.manager.config.GeneralSettingProperties;
import com.dsh.manager.domain.entity.DictHis;
import com.dsh.manager.domain.entity.DictItem;
import com.dsh.manager.repository.DictHisMapper;
import com.dsh.manager.repository.DictMapper;
import com.dsh.manager.repository.DictVersionMapper;
import com.dsh.manager.service.auth.AuthPermitPaths;
import com.dsh.manager.service.feedback.FeedbackAttachmentSettings;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 启动自愈：存量库没有执行 20261115 增量脚本时，管控台「通用配置」也必须能看到
 * 「鉴权与安全 → 鉴权放行路径」；已有行（含运营改过的值）绝不能被覆盖。
 *
 * <p>不依赖 DB / Redis：Mapper 与事务管理器全部 mock。
 */
class GeneralSettingEnsurePermitTest {

    private static DictItem permitRow(String value) {
        DictItem row = new DictItem();
        row.setId(7L);
        row.setDictTypeCode(AuthPermitPaths.SETTING_KEY);
        row.setDictTypeName(AuthPermitPaths.SETTING_BLOCK);
        row.setDictValue(value);
        row.setDeleted(0);
        return row;
    }

    private static PlatformTransactionManager txManager() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(mock(TransactionStatus.class));
        return tx;
    }

    @Test
    void initSeedsMissingPermitPathsRowWithDefaultValue() {
        DictMapper dictMapper = mock(DictMapper.class);
        DictVersionMapper versionMapper = mock(DictVersionMapper.class);
        DictHisMapper hisMapper = mock(DictHisMapper.class);
        GeneralSettingRedisSupport redis = mock(GeneralSettingRedisSupport.class);
        DictItem row = permitRow(AuthPermitPaths.DEFAULT_VALUE);

        // 首次全量刷新看不到该行；补种后第二次刷新能看到它。
        when(dictMapper.selectList(any())).thenReturn(List.of(), List.of(row));
        when(dictMapper.insertIfAbsent(anyString(), anyString(), anyString())).thenReturn(1);
        when(dictMapper.selectOne(any())).thenReturn(row);
        when(versionMapper.lastVersion()).thenReturn(2L);

        GeneralSettingProperties props = new GeneralSettingProperties();
        props.setSnapshotPath("target/general-setting-ensure-missing-test.json");
        GeneralSettingService service = new GeneralSettingService(
                dictMapper, versionMapper, hisMapper, props, redis, txManager());
        service.init();

        verify(dictMapper).insertIfAbsent(AuthPermitPaths.SETTING_KEY,
                AuthPermitPaths.DEFAULT_VALUE, AuthPermitPaths.SETTING_BLOCK);
        // 启动自愈还会补齐 4 个 Centrifugo 轮换配置项 + 1 个反馈附件存储路径 + 5 个 OIDC TTL（共 11 次 insertIfAbsent）。
        verify(dictMapper, times(4)).insertIfAbsent(startsWith("centrifugo"), anyString(), anyString());
        verify(dictMapper).insertIfAbsent(FeedbackAttachmentSettings.SETTING_KEY,
                FeedbackAttachmentSettings.DEFAULT_VALUE, FeedbackAttachmentSettings.BLOCK);
        verify(dictMapper, times(5)).insertIfAbsent(startsWith("oidc"), anyString(), anyString());
        verify(versionMapper, times(11)).incrementVersion();
        verify(hisMapper, times(11)).insert(any(DictHis.class));
        assertEquals(AuthPermitPaths.DEFAULT_VALUE, service.getValue(AuthPermitPaths.SETTING_KEY));
        service.shutdown();
    }

    @Test
    void initKeepsExistingValueAndDoesNotOverwrite() {
        DictMapper dictMapper = mock(DictMapper.class);
        DictVersionMapper versionMapper = mock(DictVersionMapper.class);
        DictHisMapper hisMapper = mock(DictHisMapper.class);
        GeneralSettingRedisSupport redis = mock(GeneralSettingRedisSupport.class);
        String customized = "/api/v1/auth/register,/actuator/health";

        when(dictMapper.selectList(any())).thenReturn(List.of(permitRow(customized)));

        GeneralSettingProperties props = new GeneralSettingProperties();
        props.setSnapshotPath("target/general-setting-ensure-existing-test.json");
        GeneralSettingService service = new GeneralSettingService(
                dictMapper, versionMapper, hisMapper, props, redis, txManager());
        service.init();

        // 鉴权放行配置行已存在，不能被覆盖；但 Centrifugo 轮换配置项与反馈附件路径是新增必需项，会尝试补种。
        verify(dictMapper, never()).insertIfAbsent(eq(AuthPermitPaths.SETTING_KEY), anyString(), anyString());
        verify(dictMapper, times(4)).insertIfAbsent(startsWith("centrifugo"), anyString(), anyString());
        verify(dictMapper).insertIfAbsent(eq(FeedbackAttachmentSettings.SETTING_KEY), anyString(), anyString());
        // insertIfAbsent 未 stub，默认返回 0（视为已由其它节点补种），因此不会新增版本号。
        verify(versionMapper, never()).incrementVersion();
        assertEquals(customized, service.getValue(AuthPermitPaths.SETTING_KEY));
        service.shutdown();
    }
}
