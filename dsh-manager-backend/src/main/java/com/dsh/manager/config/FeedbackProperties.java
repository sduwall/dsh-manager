package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 【设置 - 意见反馈】业务参数（{@code dsh.feedback.*}）。
 *
 * <p>提交限流已统一收敛到「全局 API 限流」（{@code tbl_api_rate_limit} + 拦截器），
 * 此处仅保留幂等相关参数。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "dsh.feedback")
public class FeedbackProperties {

    /** 幂等窗口（分钟）：同一 fingerprint 在该窗口内重复提交直接返回原记录。 */
    private int idempotentWindowMinutes = 30;
}
