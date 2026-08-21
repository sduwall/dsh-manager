package com.dsh.manager.service.partition;

import com.dsh.manager.config.ClientReportProperties;
import com.dsh.manager.repository.PartitionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 分区维护服务：预建 / 清理 / p_max 监控。
 *
 * <p>针对明细表 {@code tbl_client_session_report_log} 的按月 RANGE 分区。
 * <ul>
 *   <li>预建：当前月 + 未来 N 月缺失者从 {@code p_max} 用 {@code REORGANIZE} 切出；幂等。</li>
 *   <li>清理：{@code < 当前月 − 保留期} 的分区 {@code DROP PARTITION}；{@code p_max} 永不删。</li>
 *   <li>p_max 监控：行数超阈值告警。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PartitionService {

    private static final String TABLE_NAME = "tbl_client_session_report_log";
    private static final String P_MAX = "p_max";
    private static final DateTimeFormatter PARTITION_FMT = DateTimeFormatter.ofPattern("yyyyMM");

    private final PartitionMapper partitionMapper;
    private final ClientReportProperties properties;

    /**
     * 分区维护主入口：预建 + 清理 + p_max 监控。
     *
     * @return 维护结果摘要
     */
    public String maintain() {
        List<Map<String, Object>> partitions = partitionMapper.selectPartitions(TABLE_NAME);
        Set<String> existingNames = new HashSet<>();
        long pmaxRows = 0;
        long pmaxBytes = 0;

        for (Map<String, Object> p : partitions) {
            String name = String.valueOf(p.get("PARTITION_NAME"));
            existingNames.add(name);
            if (P_MAX.equals(name)) {
                pmaxRows = toLong(p.get("TABLE_ROWS"));
                pmaxBytes = toLong(p.get("DATA_LENGTH"));
            }
        }

        StringBuilder report = new StringBuilder();
        int prebuilt = prebuild(existingNames, report);
        int dropped = cleanup(existingNames, report);

        // p_max 监控
        if (pmaxRows > properties.getPmaxAlertRows()) {
            log.error("[Partition] p_max 行数 {} 超阈值 {}，预建可能失效，请检查！数据可能落入 p_max 无法按月裁剪",
                    pmaxRows, properties.getPmaxAlertRows());
            report.append(String.format("p_max 告警：行数=%d 超阈值=%d；", pmaxRows, properties.getPmaxAlertRows()));
        } else {
            report.append(String.format("p_max 行数=%d 大小=%s；", pmaxRows, formatBytes(pmaxBytes)));
        }

        report.insert(0, String.format("预建=%d 清理=%d ", prebuilt, dropped));
        return report.toString();
    }

    /**
     * 预建缺失分区：当前月 + 未来 N 月，从 p_max REORGANIZE 切出。
     *
     * @return 实际新建分区数
     */
    private int prebuild(Set<String> existingNames, StringBuilder report) {
        YearMonth current = YearMonth.now();
        int prebuildMonths = properties.getPartitionPrebuildMonths();
        List<String> toCreate = new ArrayList<>();

        for (int i = 0; i <= prebuildMonths; i++) {
            YearMonth ym = current.plusMonths(i);
            String partName = "p_" + ym.format(PARTITION_FMT);
            if (!existingNames.contains(partName)) {
                toCreate.add(partName);
            }
        }

        if (toCreate.isEmpty()) {
            return 0;
        }

        // 构建 REORGANIZE p_max INTO (新分区..., p_max)
        YearMonth currentMonth = YearMonth.now();
        StringBuilder ddl = new StringBuilder();
        ddl.append("ALTER TABLE ").append(TABLE_NAME)
                .append(" REORGANIZE PARTITION ").append(P_MAX).append(" INTO (");

        for (int i = 0; i < toCreate.size(); i++) {
            String partName = toCreate.get(i);
            // 从分区名解析月份
            YearMonth ym = YearMonth.parse(partName.substring(2), PARTITION_FMT);
            LocalDate upperBound = ym.plusMonths(1).atDay(1);
            if (i > 0) {
                ddl.append(", ");
            }
            ddl.append("PARTITION ").append(partName)
                    .append(" VALUES LESS THAN (TO_DAYS('").append(upperBound).append("'))");
        }
        ddl.append(", PARTITION ").append(P_MAX).append(" VALUES LESS THAN MAXVALUE)");

        try {
            partitionMapper.reorganize(ddl.toString());
            log.info("[Partition] 预建分区成功: {}", toCreate);
            report.append("预建:").append(toCreate).append("; ");
            return toCreate.size();
        } catch (Exception e) {
            log.error("[Partition] 预建分区失败 DDL=[{}] err={}", ddl, e.getMessage(), e);
            report.append("预建失败:").append(e.getMessage()).append("; ");
            return 0;
        }
    }

    /**
     * 清理超期分区：< 当前月 − 保留期的分区 DROP PARTITION；p_max 永不删。
     *
     * @return 实际删除分区数
     */
    private int cleanup(Set<String> existingNames, StringBuilder report) {
        YearMonth current = YearMonth.now();
        YearMonth cutoff = current.minusMonths(properties.getLogRetentionMonths());
        List<String> toDrop = new ArrayList<>();

        for (String name : existingNames) {
            if (P_MAX.equals(name) || !name.startsWith("p_")) {
                continue;
            }
            try {
                YearMonth ym = YearMonth.parse(name.substring(2), PARTITION_FMT);
                if (ym.isBefore(cutoff)) {
                    toDrop.add(name);
                }
            } catch (Exception e) {
                log.warn("[Partition] 无法解析分区月份: {}", name);
            }
        }

        int dropped = 0;
        for (String name : toDrop) {
            String ddl = "ALTER TABLE " + TABLE_NAME + " DROP PARTITION " + name;
            try {
                partitionMapper.dropPartition(ddl);
                dropped++;
                log.info("[Partition] 清理分区成功: {}", name);
            } catch (Exception e) {
                log.error("[Partition] 清理分区失败 {} err={}", name, e.getMessage(), e);
            }
        }
        if (dropped > 0) {
            report.append("清理:").append(toDrop).append("; ");
        }
        return dropped;
    }

    private static long toLong(Object val) {
        if (val == null) {
            return 0L;
        }
        if (val instanceof Number) {
            return ((Number) val).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(val));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + "B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1fKB", bytes / 1024.0);
        }
        return String.format("%.1fMB", bytes / (1024.0 * 1024));
    }
}
