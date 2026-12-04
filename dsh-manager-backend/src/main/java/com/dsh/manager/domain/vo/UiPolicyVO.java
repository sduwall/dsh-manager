package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 客户端界面策略：分页档位口径。
 *
 * <p>档位与上限都在管控端「通用配置」里维护（{@code pageSize} / {@code maxPageSize}），
 * 客户端只读不算，避免两边各写一套默认值后对不上。客户端拿不到本接口时自行退回本地默认。
 */
@Data
public class UiPolicyVO {

    /** 每页条数候选档位，已去重升序，且都不超过 {@link #maxPageSize}。 */
    private List<Integer> pageSizeOptions = new ArrayList<>();

    /** 默认档位：能包含 10 就用 10，否则取最小档。 */
    private Integer defaultPageSize;

    /** 单页条数上限（通用配置 · 最大每页条数）。 */
    private Integer maxPageSize;
}
