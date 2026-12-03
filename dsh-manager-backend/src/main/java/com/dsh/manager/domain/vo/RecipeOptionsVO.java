package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 配方授权编辑器候选项。
 *
 * <p>配方没有本地角色，因此角色列的是 IdP 全局角色（与工作台页刻意不同）：
 * 「哪个角色能用这批配方」通常按部门/岗位角色下发，而不是逐人指定。
 */
@Data
public class RecipeOptionsVO {

    private List<RoleOption> roles = new ArrayList<>();
    private List<UserOption> users = new ArrayList<>();

    @Data
    public static class RoleOption {
        private String roleCode;
        private String roleName;
    }

    @Data
    public static class UserOption {
        private String sub;
        private String username;
        private String displayName;
    }
}
