package com.dsh.manager.domain.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 工作台授权编辑器候选项：角色编码 + 用户简要信息。 */
@Data
public class WorkspaceOptionsVO {

    private List<String> roles = new ArrayList<>();
    private List<UserOption> users = new ArrayList<>();

    @Data
    public static class UserOption {
        private String sub;
        private String username;
        private String displayName;
    }
}
