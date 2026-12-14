package com.dsh.manager.service.auth;

import com.dsh.manager.domain.dto.ClientAccessContext;
import com.dsh.manager.domain.dto.ClientAccessContextResolver;
import com.dsh.manager.repository.UserGroupMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 构建带登录身份的访问上下文（客户端自报维度 + OIDC 身份 + 用户组）。
 *
 * <p>能力目录的「指定用户组 / 角色 / 用户可用」必须按登录身份判定，客户端不可自报；
 * 各组码以管控端 {@code tbl_user_group} / {@code tbl_user_group_member} 为准。
 *
 * <p>未登录（内部调用 / 单测）时退化为纯客户端自报上下文，与改造前行为一致。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CallerAccessContextService {

    private final UserGroupMapper userGroupMapper;

    /** 当前请求的访问上下文：客户端自报维度 + 登录身份（sub / 用户名 / 组 / 角色）。 */
    public ClientAccessContext of(String clientMac, String clientIp, String clientUser,
                                 String clientTenant, String clientWorkspace) {
        OidcPrincipal principal = AuthContext.current();
        if (principal == null) {
            return ClientAccessContextResolver.of(clientMac, clientIp, clientUser, clientTenant, clientWorkspace);
        }
        return ClientAccessContextResolver.of(clientMac, clientIp, clientUser, clientTenant, clientWorkspace,
                principal.sub(), principal.username(), groupsOf(principal.sub()), principal.roles());
    }

    /** 某用户的组码；查库失败按「无分组」处理（受限能力不因故障被放开）。 */
    public List<String> groupsOf(String sub) {
        if (sub == null || sub.isBlank()) {
            return List.of();
        }
        try {
            List<String> codes = userGroupMapper.selectGroupCodesBySub(sub);
            return codes == null ? List.of() : codes;
        } catch (Exception e) {
            log.warn("[Catalog] 查询用户分组失败 sub={} err={}", sub, e.toString());
            return List.of();
        }
    }
}
