package com.dsh.manager.service.push;

import com.dsh.manager.config.CentrifugoProperties;
import com.dsh.manager.service.config.GeneralSettingService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CentrifugoCredentialServiceTest {

    private CentrifugoProperties props() {
        CentrifugoProperties p = new CentrifugoProperties();
        p.setApiKey("env-api");
        p.setHmacSecret("env-hmac");
        p.setPreviousHmacSecret("env-prev");
        p.setPreviousHmacValidUntil(111L);
        return p;
    }

    @Test
    void fallsBackToEnvWhenDbEmpty() {
        GeneralSettingService settings = mock(GeneralSettingService.class);
        when(settings.getRawValue(anyString())).thenReturn(null);
        CentrifugoCredentialService svc = new CentrifugoCredentialService(props(), settings);

        assertEquals("env-api", svc.apiKey());
        assertEquals("env-hmac", svc.hmacSecret());
        assertEquals("env-prev", svc.previousHmacSecret());
        assertEquals(111L, svc.previousHmacValidUntil());
    }

    @Test
    void dbValuesOverrideEnvImmediately() {
        GeneralSettingService settings = mock(GeneralSettingService.class);
        when(settings.getRawValue(CentrifugoSettings.API_KEY)).thenReturn("db-api");
        when(settings.getRawValue(CentrifugoSettings.HMAC_SECRET)).thenReturn("db-hmac");
        when(settings.getRawValue(CentrifugoSettings.HMAC_PREVIOUS_SECRET)).thenReturn("  ");
        when(settings.getRawValue(CentrifugoSettings.HMAC_PREVIOUS_VALID_UNTIL)).thenReturn("  222  ");
        CentrifugoCredentialService svc = new CentrifugoCredentialService(props(), settings);

        assertEquals("db-api", svc.apiKey());
        assertEquals("db-hmac", svc.hmacSecret());
        // DB 中空白视为未设置，回退到环境变量
        assertEquals("env-prev", svc.previousHmacSecret());
        assertEquals(222L, svc.previousHmacValidUntil());
    }

    @Test
    void malformedTimestampFallsBackToEnv() {
        GeneralSettingService settings = mock(GeneralSettingService.class);
        when(settings.getRawValue(CentrifugoSettings.HMAC_PREVIOUS_VALID_UNTIL)).thenReturn("not-a-number");
        CentrifugoCredentialService svc = new CentrifugoCredentialService(props(), settings);

        assertEquals(111L, svc.previousHmacValidUntil());
    }
}
