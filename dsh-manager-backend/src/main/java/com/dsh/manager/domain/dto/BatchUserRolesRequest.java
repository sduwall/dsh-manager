package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.List;

/**
 * 用户批量授权请求：{@code roles} 会被追加到每个用户现有角色上（不清空原有角色），
 * 这是「批量给几个人开同一个权限」的常见诉求；要收回权限请用单人编辑。
 */
@Data
public class BatchUserRolesRequest {

    private List<String> subs;

    private List<String> roles;
}
