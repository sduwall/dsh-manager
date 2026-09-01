package com.dsh.manager.service.ratelimit;

import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Condition;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 仅在 {@code redis.enabled=true} 时装配（与项目 Redis 加速层开关一致）。
 *
 * <p>用于 {@link RedisRateCounter}：Redis 启用时装配为首选计数器；
 * 否则由 {@link DbRateCounter}({@code @ConditionalOnMissingBean}) 兜底（走数据库计数）。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Conditional(OnRedisEnabledCondition.class)
public @interface ConditionalOnPropertyExists {
}
