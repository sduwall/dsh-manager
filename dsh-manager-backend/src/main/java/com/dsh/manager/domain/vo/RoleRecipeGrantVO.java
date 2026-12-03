package com.dsh.manager.domain.vo;

import lombok.Data;

/**
 * 角色视角的一条配方授权（RBAC 集中管理用）。
 *
 * <p>与 {@code tbl_recipe_grant} 的一行对应：角色 × 配方 × 权限。
 * 角色页的编辑器一次拉全部配方，未授权的行也返回（{@code permission} 为空），
 * 这样「新增授权」与「取消授权」在同一张表里完成，不用分两次请求。
 * 只读回显，不参与客户端下发；客户端只看「我能不能用这条配方」的最终结果。
 */
@Data
public class RoleRecipeGrantVO {

    private Long recipeId;
    private String recipeCode;
    private String titleZh;
    /** 配方建议的 profile：与工作台授权存在继承关系，回显出来便于判断是否已经间接可用。 */
    private String suggestedProfile;
    /** MANAGE=可维护（隐含使用） / USE=仅可使用 / null=该角色未授权。 */
    private String permission;
}
