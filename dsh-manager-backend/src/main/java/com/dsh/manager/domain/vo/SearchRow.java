package com.dsh.manager.domain.vo;

import lombok.Data;

/** 搜索命中的一行（各模块 SQL 统一投影成三列，避免每种类型一个 VO）。 */
@Data
public class SearchRow {

    private String id;
    private String title;
    private String subtitle;
}
