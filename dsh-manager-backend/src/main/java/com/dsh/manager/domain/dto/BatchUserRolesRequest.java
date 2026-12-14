package com.dsh.manager.domain.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户批量授权请求：{@code roles} 会被追加到每个用户现有角色上（不清空原有角色），
 * 这是「批量给几个人开同一个权限」的常见诉求；要收回权限请用单人编辑。
 *
 * <p>{@code expireTime} 为本次新授予角色的统一到期时间（null=永久）；
 * 对用户已持有的同名角色，保留其原有到期时间，不会被批量操作覆盖。
 */
@Data
public class BatchUserRolesRequest {

    private List<String> subs;

    private List<String> roles;

    /** 新授予角色的统一到期时间；null=永久。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "Asia/Shanghai")
    private LocalDateTime expireTime;
}
