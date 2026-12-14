package com.dsh.manager.domain.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 单个角色的授权项：角色编码 + 到期时间。
 *
 * <p>{@code expireTime} 为 {@code null} 表示永久授权；传一个早于当前的时间表示
 * 立即失效（后端不拦截过去时间，以便回显/保留历史到期值）。
 */
@Data
public class UserRoleGrantRequest {

    /** 角色编码，必须是 tbl_oidc_role 中存在的角色。 */
    private String roleCode;

    /** 到期时间（Asia/Shanghai）；null=永久。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime expireTime;
}
