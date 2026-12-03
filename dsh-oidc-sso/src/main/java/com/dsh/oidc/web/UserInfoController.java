package com.dsh.oidc.web;

import com.dsh.oidc.store.OidcRepository.SsoUser;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** UserInfo 端点：资源服务拿 access_token 换取真实用户信息。 */
@RestController
public class UserInfoController {

    private final OidcSupport support;

    public UserInfoController(OidcSupport support) {
        this.support = support;
    }

    @RequestMapping(value = "/userinfo", method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<Map<String, Object>> userinfo(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw OidcException.invalidToken("缺少 Bearer 令牌");
        }
        String token = authorization.substring(7).trim();
        Map<String, Object> claims;
        try {
            claims = support.verifyAccessToken(token);
        } catch (Exception error) {
            throw OidcException.invalidToken("令牌无效或已过期");
        }
        Object sub = claims.get("sub");
        if (sub == null) {
            throw OidcException.invalidToken("令牌缺少 sub");
        }
        // 从用户目录读取最新资料，而不是复用 JWT 里的快照
        SsoUser user = support.repository().findUserBySub(sub.toString())
                .orElseThrow(() -> OidcException.invalidToken("用户不存在或已停用"));
        // 停用账号立即失效：此前只查存在性，导致 is_enabled=0 仍可换取用户资料。
        if (!user.enabled()) {
            throw OidcException.invalidToken("用户不存在或已停用");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sub", user.sub());
        body.put("preferred_username", user.username());
        body.put("name", user.name() == null || user.name().isBlank() ? user.username() : user.name());
        if (user.email() != null && !user.email().isBlank()) {
            body.put("email", user.email());
        }
        // 供管控端按权限渲染菜单/按钮；服务端鉴权仍以 access_token 里的 permissions 为准。
        body.put("roles", support.repository().listRolesBySub(user.sub()));
        body.put("permissions", support.repository().listPermissionsBySubWithMenus(user.sub()));
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(body);
    }
}
