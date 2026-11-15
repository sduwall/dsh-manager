package com.dsh.manager.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * 鉴权策略配置（{@code security.auth.*}）。
 *
 * <p><b>核心约定：默认拒绝。</b>除通用配置表 {@code authPermitAllPaths} 登记的路径外，
 * 所有请求（包括之后新增的接口）都必须携带有效 OIDC access_token。
 * 以前是「列出哪些路径要保护」，新加接口忘记登记就等于裸奔；现在反过来，
 * 要匿名访问必须显式登记，漏配只会变成「多一层保护」而不是「少一层保护」。
 *
 * <p>运行时清单由 {@code AuthPermitPaths} 从 tbl_dict 快照读取，改配置即时生效；
 * 本类的 {@link #permitAllPaths} 只在「配置表缺该行」时作为冷启动兜底，默认留空。
 *
 * <p>{@code security.auth.oidc.*} 由 {@link OidcResourceProperties} 单独绑定，
 * 与本类同属 {@code security.auth} 前缀但互不影响（未知字段默认忽略）。
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "security.auth")
public class SecurityAuthProperties {

    /**
     * 冷启动兜底的匿名放行路径（Ant 风格），<b>不是运行时清单</b>。
     *
     * <p>运行时以通用配置表 {@code tbl_dict.authPermitAllPaths} 为准，在管控端
     * 「通用配置 → 鉴权与安全」修改后即时生效、不需要重启。仅当配置表缺这一行
     * （表未建、DB 不可用、本地快照过期）时才使用本项，默认空清单 = 零豁免。
     *
     * <p>本类与 yml 都不硬编码任何放行路径，避免「两处清单不一致」。
     * 特殊场景（例如 DB 长期不可用仍需开放注册）才用启动参数或环境变量显式指定：
     * <pre>
     *   --security.auth.permit-all-paths[0]=/api/v1/auth/register
     *   SECURITY_AUTH_PERMIT_ALL_PATHS=/api/v1/auth/register
     * </pre>
     * CORS 预检（OPTIONS）由 AuthFilter 在协议层单独放行，不占用此清单。
     */
    private List<String> permitAllPaths = new ArrayList<>();

    /**
     * 允许调用「用户 / 角色 / 权限管理接口」的 OIDC client_id。
     *
     * <p>桌面客户端（{@code wall-harness-desk}）不在其中：它没有管理员概念，
     * 只放行「查看自己 / 更新自己」，即便被误授予管理权限也无法查询其他用户。
     * 新增管控端客户端时把 client_id 追加到这里即可，无需改代码。
     */
    private List<String> consoleClientIds = new ArrayList<>(List.of("dsh-manager-console"));
}
