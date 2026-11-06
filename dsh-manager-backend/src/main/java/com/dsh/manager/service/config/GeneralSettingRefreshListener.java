package com.dsh.manager.service.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Redis 订阅者：收到版本变更广播后，延迟一小段随机时间再按版本拉增量。
 *
 * <p>消息体只有版本号，不含任何配置值；节点始终回源 DB（tbl_dict_version → tbl_dict_his → tbl_dict），
 * 因此消息丢失、乱序、重复都无害，另有定时版本探测与全量校对兜底。
 * 仅在 {@code redis.enabled=true} 时由 {@link GeneralSettingRedisConfig} 注册到频道。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GeneralSettingRefreshListener implements MessageListener {

    private final GeneralSettingService service;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        long version = -1L;
        try {
            version = Long.parseLong(new String(message.getBody(), StandardCharsets.UTF_8).trim());
        } catch (NumberFormatException e) {
            log.debug("[GeneralSetting] 收到非版本号广播, 仍按 DB 版本探测处理");
        }
        service.scheduleIncrementalApply(version);
    }
}
