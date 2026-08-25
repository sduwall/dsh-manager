package com.dsh.manager.common;

import com.dsh.manager.domain.dto.EffectivePeriod;
import com.dsh.manager.domain.vo.EffectivePeriodVO;
import com.dsh.manager.exception.ParamValidateException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 生效时间区间编解码工具。
 *
 * <p>存储格式为逗号分隔的 {@code startHour-endHour}（左闭右开，startHour 取 0~23，endHour 取 1~24），
 * 如 {@code "1-4,10-15"} 表示每天 1:00~3:59 与 10:00~14:59 生效（4 点、15 点起不生效）；
 * 空字符串/null 表示全天生效。
 *
 * <p>解析时按 startHour 升序归一化，并校验区间合法性与重叠。
 */
public final class EffectivePeriodUtils {

    /** startHour 取值范围：0~23 */
    private static final int MIN_START_HOUR = 0;
    private static final int MAX_START_HOUR = 23;
    /** endHour 取值范围：1~24（24 表示生效至当天 23:59） */
    private static final int MIN_END_HOUR = 1;
    private static final int MAX_END_HOUR = 24;

    private EffectivePeriodUtils() {
    }

    /**
     * 校验并序列化为存储字符串。
     *
     * @param periods 区间列表，null 或空表示全天生效（返回 null）
     * @return 形如 {@code "1-4,10-15"} 的字符串；全天生效返回 null
     * @throws ParamValidateException 小时越界、start ≥ end 或区间重叠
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
            if (start < MIN_START_HOUR || start > MAX_START_HOUR) {
                throw new ParamValidateException("生效时间区间的起始小时必须在 0~23 之间，当前: " + start);
            }
            if (end < MIN_END_HOUR || end > MAX_END_HOUR) {
                throw new ParamValidateException("生效时间区间的结束小时必须在 1~24 之间，当前: " + end);
            }
            if (start >= end) {
                throw new ParamValidateException("生效时间区间的起始小时必须小于结束小时，当前: " + start + "-" + end);
            }
            sorted.add(new EffectivePeriod(start, end));
        }
        sorted.sort(Comparator.comparingInt(EffectivePeriod::getStartHour));

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sorted.size(); i++) {
            EffectivePeriod cur = sorted.get(i);
            if (i > 0) {
                EffectivePeriod prev = sorted.get(i - 1);
                // 左闭右开，prev.end == cur.start 视为相邻不重叠
                if (cur.getStartHour() < prev.getEndHour()) {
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
     * 反序列化存储字符串为展示用区间列表（小时补上分钟，如 {@code 1 → "1:00"}）。
     *
     * @param storage 形如 {@code "1-4,10-15"}；null/空返回空列表（表示全天生效）
     */
    public static List<EffectivePeriodVO> toView(String storage) {
        List<EffectivePeriod> periods = fromStorage(storage);
        List<EffectivePeriodVO> result = new ArrayList<>(periods.size());
        for (EffectivePeriod p : periods) {
            result.add(new EffectivePeriodVO(formatHour(p.getStartHour()), formatHour(p.getEndHour())));
        }
        return result;
    }

    /** 小时格式化为 {@code H:00}（不补前导零），null 返回 null。 */
    private static String formatHour(Integer hour) {
        return hour == null ? null : hour + ":00";
    }

    /**
     * 判断给定小时是否落在生效区间内（左闭右开）。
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
            if (hour >= p.getStartHour() && hour < p.getEndHour()) {
                return true;
            }
        }
        return false;
    }
}
