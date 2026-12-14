package com.dsh.oidc.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * 可选的配置变更实时唤醒：订阅管控端通用配置保存后发布的频道。
 *
 * <p>频道名必须与管控端 {@code GeneralSettingProperties.redisChannel}
 * （默认 {@code dsh:general-setting:refresh}）保持一致。收到任意消息都触发一次
 * {@link OidcTtlProvider#refresh()}；消息体是版本号，这里不解析——轮询兜底会保证
 * 最终一致，因此 Redis 消息丢失或本服务短暂离线都不影响正确性。
 *
 * <p>默认关闭（{@code dsh.oidc.redis.enabled=false}）：IdP 不强制依赖 Redis，
 * 未启用时仅靠定时轮询（默认 10s）。启用时需通过 {@code spring.data.redis.*}
 * 或 {@code DSH_REDIS_*} 配好连接。
 */
@Configuration
@ConditionalOnProperty(prefix = "dsh.oidc.redis", name = "enabled", havingValue = "true")
public class OidcTtlRedisConfig {

    public static final String CHANNEL = "dsh:general-setting:refresh";

    @Bean
    public RedisMessageListenerContainer oidcTtlRefreshContainer(
            RedisConnectionFactory connectionFactory, OidcTtlProvider ttlProvider) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        // 不解析消息体，收到即刷新；直接使用原始 Message，避免序列化器差异导致反序列化失败。
        container.addMessageListener((message, pattern) -> ttlProvider.refresh(), new ChannelTopic(CHANNEL));
        return container;
    }
}
