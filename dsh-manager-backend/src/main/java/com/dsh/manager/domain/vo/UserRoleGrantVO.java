package com.dsh.manager.domain.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户角色授权明细（含到期时间）。
 *
 * <p>{@code expired} 由 Service 按当前时间计算；{@code sub} 仅用于列表批量分组，
 * 不对外序列化。
 */
@Data
public class UserRoleGrantVO {

    /** 所属用户 sub，仅批量查询分组用，不输出到 JSON。 */
    @JsonIgnore
    private String sub;

    private String roleCode;

    /** 到期时间；null=永久。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime expireTime;

    /** 是否已过期（expireTime 非空且早于当前时间）。 */
    private Boolean expired;
}
