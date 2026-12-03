package com.dsh.manager.domain.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/** 全局搜索结果：按模块分组，前端直接渲染分组列表。 */
@Data
public class SearchResultVO {

    private List<Group> groups = new ArrayList<>();

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Group {
        /** 模块标识（user / plugin / recipe / workspace / model / feedback / notice / compat）。 */
        private String key;
        private String label;
        private List<Item> items = new ArrayList<>();

        public Group(String key, String label) {
            this.key = key;
            this.label = label;
        }
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Item {
        private String id;
        private String title;
        private String subtitle;
        /** 点击后跳转的管控端路径。 */
        private String path;
    }
}
