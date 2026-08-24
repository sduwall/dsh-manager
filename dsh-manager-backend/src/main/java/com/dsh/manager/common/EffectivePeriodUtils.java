package com.dsh.manager.common;

import com.dsh.manager.domain.dto.EffectivePeriod;
import com.dsh.manager.exception.ParamValidateException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 生效时间区间编解码工具。
 *
 * <p>存储格式为逗号分隔的 {@code startHour-endHour} 闭区间（小时取值 0~23），
 * 如 {@code "1-4,10-15"} 表示每天 01:00~04:59 与 10:00~15:59 生效；
 * 空字符串/null 表示全天生效。
 *
 * <p>解析时按 startHour 升序归一化，并校验区间合法性与重叠。
 */
public final class EffectivePeriodUtils {

    private static final int MIN_HOUR = 0;
    private static final int MAX_HOUR = 23;

    private EffectivePeriodUtils() {
    }

    /**
     * 校验并序列化为存储字符串。
     *
     * @param periods 区间列表，null 或空表示全天生效（返回 null）
     * @return 形如 {@code "1-4,10-15"} 的字符串；全天生效返回 null
     * @throws ParamValidateException 小时越界、start &gt; end 或区间重叠
     */
    public static String toStorage(List<EffectivePeriod> periods) {
        if (periods == null || periods.isEmpty()) {
            return null;
        }
        List<EffectivePeriod> sorted = new ArrayList<>(periods.size());
        for (EffectivePeriod p : periods) {
            if (p == null || p.getStartHour() == null || p.getEndHour() == null) {
                throw new ParamValidateException("生效时间区间的起止小时不能为空");
            }
            int start = p.getStartHour();
            int end = p.getEndHour();
            if (start < MIN_HOUR || start > MAX_HOUR || end < MIN_HOUR || end > MAX_HOUR) {
                throw new ParamValidateException("生效时间区间的小时必须在 0~23 之间，当前: " + start + "-" + end);
            }
            if (start > end) {
                throw new ParamValidateException("生效时间区间的起始小时不能大于结束小时，当前: " + start + "-" + end);
            }
            sorted.add(new EffectivePeriod(start, end));
        }
        sorted.sort(Comparator.comparingInt(EffectivePeriod::getStartHour));

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sorted.size(); i++) {
            EffectivePeriod cur = sorted.get(i);
            if (i > 0) {
                EffectivePeriod prev = sorted.get(i - 1);
                if (cur.getStartHour() <= prev.getEndHour()) {
                    throw new ParamValidateException("生效时间区间存在重叠: "
                            + prev.getStartHour() + "-" + prev.getEndHour() + " 与 "
                            + cur.getStartHour() + "-" + cur.getEndHour());
                }
                sb.append(',');
            }
            sb.append(cur.getStartHour()).append('-').append(cur.getEndHour());
        }
        return sb.toString();
    }

    /**
     * 反序列化存储字符串为区间列表。
     *
     * <p>容错：非法片段直接跳过（历史脏数据不影响列表查询）。
     *
     * @param storage 形如 {@code "1-4,10-15"}；null/空返回空列表（表示全天生效）
     */
    public static List<EffectivePeriod> fromStorage(String storage) {
        List<EffectivePeriod> result = new ArrayList<>();
        if (storage == null || storage.isBlank()) {
            return result;
        }
        for (String segment : storage.split(",")) {
            String trimmed = segment.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int dash = trimmed.indexOf('-');
            if (dash <= 0 || dash == trimmed.length() - 1) {
                continue;
            }
            try {
                int start = Integer.parseInt(trimmed.substring(0, dash).trim());
                int end = Integer.parseInt(trimmed.substring(dash + 1).trim());
                result.add(new EffectivePeriod(start, end));
            } catch (NumberFormatException ignored) {
                // 跳过非法片段
            }
        }
        return result;
    }

    /**
     * 判断给定小时是否落在生效区间内。
     *
     * @param storage 存储字符串；null/空表示全天生效，恒返回 true
     * @param hour    小时（0~23）
     */
    public static boolean isEffectiveAt(String storage, int hour) {
        List<EffectivePeriod> periods = fromStorage(storage);
        if (periods.isEmpty()) {
            return true;
        }
        for (EffectivePeriod p : periods) {
            if (hour >= p.getStartHour() && hour <= p.getEndHour()) {
                return true;
            }
        }
        return false;
    }
}
