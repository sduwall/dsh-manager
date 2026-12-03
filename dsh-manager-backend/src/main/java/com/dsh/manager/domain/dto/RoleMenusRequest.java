package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 角色↔菜单关联的覆盖式保存请求。
 *
 * <p>只提交要保留的菜单编码；未出现的菜单视为取消关联。
 */
@Data
public class RoleMenusRequest {

    /** 直接关联的菜单编码列表。 */
    private List<String> menuCodes = new ArrayList<>();
}
