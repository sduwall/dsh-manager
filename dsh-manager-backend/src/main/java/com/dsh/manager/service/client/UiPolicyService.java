package com.dsh.manager.service.client;

import com.dsh.manager.domain.dto.PageSizePolicy;
import com.dsh.manager.domain.vo.UiPolicyVO;
import com.dsh.manager.service.config.GeneralSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * 客户端界面策略：把管控端「通用配置」里的分页口径翻译成客户端能直接用的整数清单。
 *
 * <p>为什么由服务端算：候选档位和上限是同一个页面上的两个配置项，二者有约束关系
 * （档位不能超过上限）。这层约束在管控端保存时已经校验过，客户端没必要也不应该再实现
 * 一遍，否则两边规则漂移时会出现「下拉里能选、请求被 40001 拒」。
 *
 * <p>兜底责任在客户端：本接口读不到（后端旧版本 / 网络不通）时客户端退回本地默认
 * 10/20/50，所以这里不做「配置缺失就报错」的处理，一律给出可用结果。
 */
@Service
@RequiredArgsConstructor
public class UiPolicyService {

    private static final String PAGE_SIZE_KEY = "pageSize";
    private static final String MAX_PAGE_SIZE_KEY = "maxPageSize";

    /** 上限的默认值与下限：与管控端 {@code GeneralSettingService} 的口径保持一致。 */
    private static final int DEFAULT_MAX = PageSizePolicy.DEFAULT_MAX;
    private static final int MIN_MAX = 10;

    /** 配置读不到时的兜底档位，与客户端本地默认（10/20/50）一致。 */
    private static final List<Integer> FALLBACK = List.of(10, 20, 50);

    private final GeneralSettingService settingService;

    public UiPolicyVO current() {
        int max = parseMax(settingService.getRawValue(MAX_PAGE_SIZE_KEY));
        List<Integer> options = parseOptions(settingService.getRawValue(PAGE_SIZE_KEY), max);
        return build(options, max);
    }

    /** 上限：非法 / 缺省退回 100，越界按 10~CEILING 收敛。 */
    static int parseMax(String raw) {
        try {
            int value = Integer.parseInt(raw == null ? "" : raw.trim());
            return Math.min(Math.max(value, MIN_MAX), PageSizePolicy.CEILING);
        } catch (NumberFormatException e) {
            return DEFAULT_MAX;
        }
    }

    /**
     * 候选档位：按逗号 / 分号 / 顿号 / 空白切分（用户可能填中文标点），去重升序，
     * 丢掉非数字、≤0 和超过上限的项——后者在管控端保存时已被拒，这里再挡一次是防历史脏数据。
     */
    static List<Integer> parseOptions(String raw, int max) {
        TreeSet<Integer> nums = new TreeSet<>();
        if (raw != null) {
            for (String seg : raw.split("[,，;；、\\s]+")) {
                if (seg.isEmpty()) {
                    continue;
                }
                try {
                    int n = Integer.parseInt(seg);
                    if (n >= 1 && n <= max) {
                        nums.add(n);
                    }
                } catch (NumberFormatException ignored) {
                    // 脏数据直接跳过，不因为一个错项让整个策略不可用
                }
            }
        }
        return new ArrayList<>(nums);
    }

    /** 档位为空就用兜底档位（超上限的丢掉）；默认档能是 10 就是 10，否则取最小档。 */
    static UiPolicyVO build(List<Integer> options, int max) {
        List<Integer> usable = new ArrayList<>(options);
        if (usable.isEmpty()) {
            for (Integer n : FALLBACK) {
                if (n <= max) {
                    usable.add(n);
                }
            }
            if (usable.isEmpty()) {
                usable.add(max);
            }
        }
        UiPolicyVO vo = new UiPolicyVO();
        vo.setPageSizeOptions(usable);
        vo.setDefaultPageSize(usable.contains(10) ? 10 : usable.get(0));
        vo.setMaxPageSize(max);
        return vo;
    }
}
