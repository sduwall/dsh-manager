package com.dsh.manager.service.config;

import com.dsh.manager.config.GeneralSettingProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * 仅当 {@code redis.enabled=true} 时装配通用配置刷新广播的订阅容器。
 * Redis 关闭时不注册监听器，集群一致性完全由
 * {@code dsh.general-setting.refresh-interval} 定时刷新兜底。
 */
@Configuration
@ConditionalOnProperty(prefix = "redis", name = "enabled", havingValue = "true")
public class GeneralSettingRedisConfig {

    @Bean
    public RedisMessageListenerContainer generalSettingListenerContainer(RedisConnectionFactory connectionFactory,
                                                                          GeneralSettingRefreshListener listener,
                                                                          GeneralSettingProperties properties) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(listener, new ChannelTopic(properties.getRedisChannel()));
        return container;
    }
}
