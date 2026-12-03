package com.dsh.manager.service.audit;

import com.dsh.manager.config.AuditProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 审计保留期清理。
 *
 * <p>审计表只追加、从不修改，天然会一直涨。{@code audit.retention-days=0}（默认）表示
 * 永久保留；管理员在配置里设成正数后，每天凌晨删掉早于该天数的记录。
 *
 * <p>默认关闭是有意为之：删审计是不可逆的合规动作，必须由运维显式开启并自行确认留存周期。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditRetentionScheduler {

    private final AuditService auditService;
    private final AuditProperties properties;

    @Scheduled(cron = "${audit.retention-cron:0 30 3 * * ?}")
    public void purge() {
        int days = properties.getRetentionDays();
        if (days <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        try {
            int removed = auditService.purgeBefore(cutoff);
            if (removed > 0) {
                log.info("[Audit] 保留期清理完成：删除 {} 条（早于 {}，保留 {} 天）", removed, cutoff, days);
            }
        } catch (Exception e) {
            log.warn("[Audit] 保留期清理失败 cutoff={} err={}", cutoff, e.getMessage());
        }
    }
}
