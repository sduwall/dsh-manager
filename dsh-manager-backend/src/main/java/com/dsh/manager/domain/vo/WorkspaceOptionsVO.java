package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 工作台授权编辑器候选项。
 *
 * <p>角色只返回当前工作台的本地角色，不再返回 IdP 全局角色，避免管理员误选其他场景角色。
 * 用户仍是全局用户列表，用于直接授权或分配为工作台角色成员。
 */
@Data
public class WorkspaceOptionsVO {

    private List<WorkspaceRoleVO> roles = new ArrayList<>();
    private List<UserOption> users = new ArrayList<>();

    @Data
    public static class UserOption {
        private String sub;
        private String username;
        private String displayName;
    }
}
