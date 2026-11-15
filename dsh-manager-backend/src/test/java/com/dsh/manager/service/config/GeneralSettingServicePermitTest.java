package com.dsh.manager.service.config;

import com.dsh.manager.config.GeneralSettingProperties;
import com.dsh.manager.domain.entity.DictItem;
import com.dsh.manager.repository.DictHisMapper;
import com.dsh.manager.repository.DictMapper;
import com.dsh.manager.repository.DictVersionMapper;
import com.dsh.manager.service.auth.AuthPermitPaths;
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
 * 通用配置写入口的放行清单校验：这个配置项直接决定哪些接口免鉴权，
 * 必须拦住 /** 这类一次误配就让全站裸奔的值；普通路径与空值照常保存。
 *
 * <p>不依赖 DB / Redis：用 mock 造一份只有 authPermitAllPaths 一行的快照。
 */
class GeneralSettingServicePermitTest {

    private GeneralSettingService serviceWithPermitRow(PlatformTransactionManager tx) {
        DictMapper dictMapper = mock(DictMapper.class);
        DictVersionMapper versionMapper = mock(DictVersionMapper.class);
        DictHisMapper hisMapper = mock(DictHisMapper.class);
        GeneralSettingRedisSupport redis = mock(GeneralSettingRedisSupport.class);

        DictItem row = new DictItem();
        row.setId(1L);
        row.setDictTypeCode(AuthPermitPaths.SETTING_KEY);
        row.setDictTypeName("鉴权与安全");
        row.setDictValue("/api/v1/auth/register");
        row.setDeleted(0);
        when(dictMapper.selectList(any())).thenReturn(List.of(row));

        GeneralSettingProperties props = new GeneralSettingProperties();
        props.setSnapshotPath("target/general-setting-permit-test.json");
        GeneralSettingService service = new GeneralSettingService(
                dictMapper, versionMapper, hisMapper, props, redis, tx);
        service.refreshFull();
        return service;
    }

    @Test
    void saveRejectsGlobalWildcardPermitPath() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        GeneralSettingService service = serviceWithPermitRow(tx);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.save(Map.of(AuthPermitPaths.SETTING_KEY, "/**")));
        assertTrue(ex.getMessage().contains("非法放行路径"));
    }

    @Test
    void saveAcceptsNormalListAndEmptyValue() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(mock(TransactionStatus.class));
        GeneralSettingService service = serviceWithPermitRow(tx);

        assertDoesNotThrow(() -> service.save(
                Map.of(AuthPermitPaths.SETTING_KEY, "/api/v1/auth/register,/actuator/health")));
        assertDoesNotThrow(() -> service.save(Map.of(AuthPermitPaths.SETTING_KEY, "")));
    }
}
