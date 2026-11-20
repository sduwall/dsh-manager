package com.dsh.manager.service.config;

import com.dsh.manager.config.GeneralSettingProperties;
import com.dsh.manager.domain.entity.DictItem;
import com.dsh.manager.repository.DictHisMapper;
import com.dsh.manager.repository.DictMapper;
import com.dsh.manager.repository.DictVersionMapper;
import com.dsh.manager.service.auth.AuthPermitPaths;
import com.dsh.manager.service.push.CentrifugoSettings;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 密钥类配置对外脱敏：接口/历史只返回掩码，内部签发与发布走 getRawValue 真实值；
 * 前端把掩码原样回传时视为「未修改」，既不写库也不触发弱密钥校验。
 */
class GeneralSettingSecretMaskTest {

    private static DictItem row(String code, String value) {
        DictItem r = new DictItem();
        r.setId(1L);
        r.setDictTypeCode(code);
        r.setDictTypeName(CentrifugoSettings.BLOCK);
        r.setDictValue(value);
        r.setDeleted(0);
        return r;
    }

    private static PlatformTransactionManager txManager() {
        PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any(TransactionDefinition.class))).thenReturn(mock(TransactionStatus.class));
        return tx;
    }

    private GeneralSettingService service(String snapshotName) {
        DictMapper dictMapper = mock(DictMapper.class);
        DictVersionMapper versionMapper = mock(DictVersionMapper.class);
        DictHisMapper hisMapper = mock(DictHisMapper.class);
        GeneralSettingRedisSupport redis = mock(GeneralSettingRedisSupport.class);
        when(versionMapper.lastVersion()).thenReturn(1L);
        when(dictMapper.selectList(any())).thenReturn(List.of(
                row(AuthPermitPaths.SETTING_KEY, AuthPermitPaths.DEFAULT_VALUE),
                row(CentrifugoSettings.API_KEY, "db-api-key-32bytes-long-enough"),
                row(CentrifugoSettings.HMAC_SECRET, "db-hmac-secret-32bytes-long-enough"),
                row(CentrifugoSettings.HMAC_PREVIOUS_SECRET, ""),
                row(CentrifugoSettings.HMAC_PREVIOUS_VALID_UNTIL, "")));

        GeneralSettingProperties props = new GeneralSettingProperties();
        props.setSnapshotPath("target/" + snapshotName);
        GeneralSettingService svc = new GeneralSettingService(
                dictMapper, versionMapper, hisMapper, props, redis, txManager());
        svc.init();
        return svc;
    }

    @Test
    void secretsAreMaskedExternallyButRawInternally() {
        GeneralSettingService svc = service("secret-mask-1.json");
        try {
            assertEquals("********", svc.getValue(CentrifugoSettings.API_KEY));
            assertEquals("********", svc.getSettings().get(CentrifugoSettings.HMAC_SECRET));
            assertEquals("db-api-key-32bytes-long-enough", svc.getRawValue(CentrifugoSettings.API_KEY));
            // 非密钥项照常明文返回
            assertEquals(AuthPermitPaths.DEFAULT_VALUE, svc.getValue(AuthPermitPaths.SETTING_KEY));
        } finally {
            svc.shutdown();
        }
    }

    @Test
    void submittingMaskIsTreatedAsUnchanged() {
        GeneralSettingService svc = service("secret-mask-2.json");
        try {
            Map<String, String> result = svc.save(Map.of(CentrifugoSettings.API_KEY, "********"));
            assertEquals("********", result.get(CentrifugoSettings.API_KEY));
            assertEquals("db-api-key-32bytes-long-enough", svc.getRawValue(CentrifugoSettings.API_KEY));
        } finally {
            svc.shutdown();
        }
    }

    @Test
    void weakSecretIsRejected() {
        GeneralSettingService svc = service("secret-mask-3.json");
        try {
            assertThrows(IllegalArgumentException.class,
                    () -> svc.save(Map.of(CentrifugoSettings.HMAC_SECRET, "short")));
        } finally {
            svc.shutdown();
        }
    }
}
