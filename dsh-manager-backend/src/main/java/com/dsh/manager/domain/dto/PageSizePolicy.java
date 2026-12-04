package com.dsh.manager.domain.dto;

/**
 * 单页条数上限的运行时策略。
 *
 * <p>上限可以在管控端「通用配置 · 最大每页条数」里改，改完各节点通过配置快照同步；
 * {@code GeneralSettingService.applySnapshot} 每次换快照时把新值写进这里，
 * {@link PageQuery} 校验时直接读静态字段，因此 PageQuery 不必依赖 Spring 容器。
 *
 * <p>硬天花板 {@link #CEILING} 只防误配（比如手滑填 100000 把库拖死），
 * 需要更大得同时改这里和前端 MAX_PAGE_SIZE_CEILING。
 */
public final class PageSizePolicy {

    /** 未配置 / 配置非法时的兜底上限，与前端 DEFAULT_MAX_PAGE_SIZE 一致。 */
    public static final int DEFAULT_MAX = 100;

    /** 允许配置的上限天花板。 */
    public static final int CEILING = 1000;

    private static volatile int max = DEFAULT_MAX;

    private PageSizePolicy() {
    }

    public static int max() {
        return max;
    }

    /** 用配置值刷新上限；空值 / 非数字退回默认值，越界按 1~CEILING 收敛。 */
    public static void apply(String raw) {
        int value;
        try {
            value = Integer.parseInt(raw == null ? "" : raw.trim());
        } catch (NumberFormatException e) {
            value = DEFAULT_MAX;
        }
        max = Math.min(Math.max(value, 1), CEILING);
    }

    /** 仅测试用：把上限恢复成默认值，避免用例之间互相污染。 */
    static void reset() {
        max = DEFAULT_MAX;
    }
}
