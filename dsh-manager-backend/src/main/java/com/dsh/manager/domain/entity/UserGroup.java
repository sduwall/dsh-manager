package com.dsh.manager.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 人员分组（{@code tbl_user_group}）：把用户按团队/项目/职责聚成一组。
 *
 * <p>分组只做「批量操作的选取单位」，不改变鉴权：权限仍然由角色与权限点决定，
 * 分组里没有任何隐含授权。这样运营可以「给运维组统一停用/统一追加角色」，
 * 又不会因为进组而意外获得权限。
 */
@Data
@TableName("tbl_user_group")
public class UserGroup {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 分组编码（唯一，字母数字与 - _）。 */
    private String groupCode;

    private String groupName;

    private String description;

    private Integer sortOrder;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
