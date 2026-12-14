package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 本地插件/技能共享配置请求。
 *
 * <p>整体替换语义：传空数组 = 收回全部共享（回到 PRIVATE）。这样管理端「保存」
 * 一次就把新增/取消都落定，不用额外调删除接口。
 */
@Data
public class LocalCapabilityShareRequest {

    private List<ShareItem> shares = new ArrayList<>();

    @Data
    public static class ShareItem {
        /** CLIENT / USER / GROUP / ROLE。 */
        private String subjectType;
        /** clientId / 用户 sub 或用户名 / 分组编码 / 角色编码。 */
        private String subjectValue;
        /** PROFILE / WORKSPACE。 */
        private String targetType;
        /** profile 名 / 工作台码。 */
        private String targetCode;
    }
}
