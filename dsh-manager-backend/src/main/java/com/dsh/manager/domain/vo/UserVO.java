package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 用户展示对象：永不包含 password_hash。 */
@Data
public class UserVO {

    private String sub;

    private String username;

    private String displayName;

    private String email;

    private Boolean enabled;

    /** 有效角色编码（未过期），多对多；过期角色仍可在 {@link #roleGrants} 中查看。 */
    private List<String> roles = new ArrayList<>();

    /** 角色授权明细（含到期时间与是否已过期），管理端列表/编辑使用。 */
    private List<UserRoleGrantVO> roleGrants = new ArrayList<>();

    /** 有效权限点（角色权限并集），供前端按权限渲染。列表接口不返回，避免逐行计算。 */
    private List<String> permissions = new ArrayList<>();

    /**
     * 列表 SQL 用 GROUP_CONCAT 一次带出的角色编码（逗号分隔），由 Service 转成 roles。
     * 仅内部传输用，不出现在接口 JSON 里。
     */
    @JsonIgnore
    private String roleCodes;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime updateTime;
}
