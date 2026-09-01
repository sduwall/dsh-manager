package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * 【设置 - 版本情况】业务参数（{@code dsh.release.*}）。
 *
 * <p>缓存仅用于加速读（版本内容读多写少），Redis 关闭或故障时降级 DB 直查，
 * 功能不受影响（与既有 Redis 加速层策略一致）。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "dsh.release")
public class ReleaseProperties {

    /** NEW 角标天数：发布时间在该天数内的版本标记为「新版本」。 */
    private int newFlagDays = 14;

    /** 版本列表缓存 TTL（Redis 可用时生效）。 */
    private Duration cacheTtl = Duration.ofMinutes(10);

    /** 单次查询最多参与排序/分页的版本条数（版本数量有限，保护性上限）。 */
    private int maxListSize = 500;
}
