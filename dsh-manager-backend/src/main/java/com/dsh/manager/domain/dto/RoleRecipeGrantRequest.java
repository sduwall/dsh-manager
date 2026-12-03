package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.List;

/**
 * 角色视角的配方授权提交体（RBAC 集中管理）。
 *
 * <p>语义是「整体覆盖」：提交的两组配方就是该角色在配方授权表里的全部位置，
 * 没列出来的会被清掉。以角色为中心维护时必须整体覆盖，否则
 * 「在角色页取消一条」和「在配方页保留一条」会互相打回，管理员无法判断最终状态。
 * 管理隐含使用，因此同一配方不需要同时出现在两组里。
 */
@Data
public class RoleRecipeGrantRequest {

    /** 该角色可管理的配方 id（隐含可使用）。 */
    private List<Long> manageRecipeIds;
    /** 该角色仅可使用的配方 id。 */
    private List<Long> useRecipeIds;
}
