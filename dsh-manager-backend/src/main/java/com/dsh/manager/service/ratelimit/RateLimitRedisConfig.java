package com.dsh.manager.service.ratelimit;

import com.dsh.manager.config.RateLimitProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * 仅当 {@code redis.enabled=true} 时装配限流规则刷新广播的订阅容器。
 */
@Configuration
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "true")
public class RateLimitRedisConfig {

    @Bean
    public RedisMessageListenerContainer rateLimitListenerContainer(RedisConnectionFactory connectionFactory,
                                                                     RateLimitRefreshListener listener,
                                                                     RateLimitSettingRefreshListener settingListener,
                                                                     RateLimitProperties properties) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(listener, new ChannelTopic(properties.getRedisChannel()));
        container.addMessageListener(settingListener, new ChannelTopic(properties.getSettingChannel()));
        return container;
    }
}
