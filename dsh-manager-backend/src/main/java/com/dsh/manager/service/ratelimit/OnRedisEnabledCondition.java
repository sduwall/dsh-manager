package com.dsh.manager.service.ratelimit;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * {@link ConditionalOnPropertyExists} 的条件实现：读取 {@code redis.enabled}。
 */
public class OnRedisEnabledCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        String enabled = context.getEnvironment().getProperty("redis.enabled");
        return Boolean.parseBoolean(enabled);
    }
}
