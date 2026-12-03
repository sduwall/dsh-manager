package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 分组成员（{@code tbl_user_group_member}）：(group_id, sub) 唯一。
 *
 * <p>用 OIDC sub 而不是用户名：用户名可以改，sub 不会变，分组不会因为改名失效。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName("tbl_user_group_member")
public class UserGroupMember {

    private Long groupId;

    private String sub;
}
