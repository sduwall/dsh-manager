package com.dsh.manager.domain.dto;

import lombok.Data;

import java.util.List;

/** 分组成员整体覆盖（前端勾选完一次性提交）。 */
@Data
public class UserGroupMembersRequest {

    private List<String> subs;
}
