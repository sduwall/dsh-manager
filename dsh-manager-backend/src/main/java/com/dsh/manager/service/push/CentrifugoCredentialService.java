package com.dsh.manager.service.push;

import com.dsh.manager.config.CentrifugoProperties;
import com.dsh.manager.service.config.GeneralSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 运行时 Centrifugo 密钥解析：DB 通用配置值优先，环境变量只作冷启动兜底。
 *
 * <p>{@link GeneralSettingService#getRawValue(String)} 读的是 volatile 不可变快照，
 * 管理端保存后本节点立即生效，其它节点经 Redis 广播 / 15s 版本探测收敛。
 * 因此轮换密钥不需要重启 dsh-manager。
 */
@Service
@RequiredArgsConstructor
public class CentrifugoCredentialService implements CentrifugoSecretProvider {

    private final CentrifugoProperties props;
    private final GeneralSettingService settings;

    @Override
    public String apiKey() {
        return firstText(settings.getRawValue(CentrifugoSettings.API_KEY), props.getApiKey());
    }

    @Override
    public String hmacSecret() {
        return firstText(settings.getRawValue(CentrifugoSettings.HMAC_SECRET), props.getHmacSecret());
    }

    @Override
    public String previousHmacSecret() {
        return firstText(settings.getRawValue(CentrifugoSettings.HMAC_PREVIOUS_SECRET),
                props.getPreviousHmacSecret());
    }

    @Override
    public long previousHmacValidUntil() {
        String raw = settings.getRawValue(CentrifugoSettings.HMAC_PREVIOUS_VALID_UNTIL);
        if (!StringUtils.hasText(raw)) {
            return props.getPreviousHmacValidUntil();
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return props.getPreviousHmacValidUntil();
        }
    }

    private static String firstText(String primary, String fallback) {
        return StringUtils.hasText(primary) ? primary : (fallback == null ? "" : fallback);
    }
}
