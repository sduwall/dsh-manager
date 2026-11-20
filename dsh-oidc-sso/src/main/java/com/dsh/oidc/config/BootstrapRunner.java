package com.dsh.oidc.config;

import com.dsh.oidc.store.KeyManager;
import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.store.OidcRepository.SsoUser;
import com.dsh.oidc.support.JwtSigner;
import com.dsh.oidc.support.Passwords;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.security.GeneralSecurityException;
import java.util.List;
import java.util.Optional;

/** 启动后确保签名密钥、RBAC 种子与初始管理员账号就绪。种子一律 INSERT IGNORE，绝不覆盖已有账号。 */
@Component
public class BootstrapRunner {

    private static final Logger log = LoggerFactory.getLogger(BootstrapRunner.class);

    private final OidcProperties properties;
    private final OidcRepository repository;
    private final KeyManager keyManager;

    public BootstrapRunner(OidcProperties properties, OidcRepository repository, KeyManager keyManager) {
        this.properties = properties;
        this.repository = repository;
        this.keyManager = keyManager;
    }

    private static final String ROLE_ADMIN = "ADMIN";
    private static final String ROLE_USER = "USER";
    /** 默认发版轨迹角色：发版记录 + 安装包管理。 */
    private static final String ROLE_RELEASE_TRACK = "RELEASE_TRACK";
    /** 资源分发管理员：模型管理 + 插件市场管理。 */
    private static final String ROLE_RESOURCE_MANAGER = "RESOURCE_MANAGER";
    /** 系统配置管理员：通用配置 + 限流配置 + 埋点配置。 */
    private static final String ROLE_SYSTEM_CONFIG = "SYSTEM_CONFIG";
    /** 反馈管理员：管控端提交、查看全部反馈与流转状态。 */
    private static final String ROLE_FEEDBACK_MANAGER = "FEEDBACK_MANAGER";
    /** 配方管理员：维护客户端配方广场目录。 */
    private static final String ROLE_RECIPE_MANAGER = "RECIPE_MANAGER";
    /** 工作台管理员：维护客户端工作台目录（归属 profile、插件白名单、技能集）。 */
    private static final String ROLE_WORKSPACE_MANAGER = "WORKSPACE_MANAGER";
    private static final List<String> USER_PERMISSIONS = List.of(
            "user:register", "user:read:self", "user:update:self");
    private static final List<String> RELEASE_TRACK_PERMISSIONS = List.of(
            "release:record:manage", "release:package:manage");
    private static final List<String> RESOURCE_MANAGER_PERMISSIONS = List.of(
            "model:manage", "plugin:manage");
    private static final List<String> SYSTEM_CONFIG_PERMISSIONS = List.of(
            "general-config:manage", "rate-limit:manage", "track-config:manage");
    private static final List<String> FEEDBACK_MANAGER_PERMISSIONS = List.of(
            "feedback:manage");
    private static final List<String> RECIPE_MANAGER_PERMISSIONS = List.of(
            "recipe:manage");
    private static final List<String> WORKSPACE_MANAGER_PERMISSIONS = List.of(
            "workspace:manage");
    /** 实时通道运维：只读监控 + 有副作用的管理，默认都授予管理员。 */
    private static final List<String> CENTRIFUGO_PERMISSIONS = List.of(
            "centrifugo:monitor", "centrifugo:manage");

    @EventListener(ApplicationReadyEvent.class)
    public void initialize() throws Exception {
        keyManager.active();
        seedRolePermissions();
        backfillUserRole();
        seedBootstrapAdmin();
        // 存量管理员与新创建的 bootstrap 管理员都要默认具备发版轨迹角色。
        backfillReleaseTrackForAdmins();
        // 模型/插件/系统配置菜单权限同样默认授予管理员（通过内置业务角色）。
        backfillAdminBusinessRoles();
        // 反馈管理权限默认授予管理员（普通用户只看自己的反馈，不能提交/流转）。
        backfillFeedbackManagerForAdmins();
        // 配方管理权限默认授予管理员。
        backfillRecipeManagerForAdmins();
        // 工作台管理权限默认授予管理员。
        backfillWorkspaceManagerForAdmins();
        // 实时通道运维权限（只读 + 管理）默认授予管理员；存量库也幂等补齐。
        grantAdminCentrifugoPermissions();
    }

    /**
     * 管理员默认具备实时通道运维权限。用 insertRolePermissionIfAbsent 幂等补齐，
     * 存量库升级后重启即可拿到新权限；不删除任何手工调整过的授权。
     */
    private void grantAdminCentrifugoPermissions() {
        List<String> codes = repository.listPermissionCodes();
        for (String code : CENTRIFUGO_PERMISSIONS) {
            if (codes.contains(code)) {
                repository.insertRolePermissionIfAbsent(ROLE_ADMIN, code);
            }
        }
    }

    private void seedBootstrapAdmin() throws GeneralSecurityException {
        OidcProperties.Bootstrap bootstrap = properties.getBootstrap();
        String username = bootstrap.getUsername();
        String password = bootstrap.getPassword();
        if (!bootstrap.isEnabled() || username == null || username.isBlank()
                || password == null || password.isBlank()) {
            return;
        }
        Optional<SsoUser> existing = repository.findUserByUsername(username);
        String sub;
        if (existing.isPresent()) {
            sub = existing.get().sub();
        } else {
            sub = "u-" + JwtSigner.sha256Hex(username).substring(0, 24);
            String hash = Passwords.hash(password);
            int inserted = repository.insertUserIfAbsent(new OidcRepository.SsoUser(
                    sub, username, hash, bootstrap.getDisplayName(), bootstrap.getEmail(), true));
            if (inserted > 0) {
                log.info("已创建初始 OIDC 账号: {}（首次登录后请立即修改密码）", username);
            }
        }
        // 存量账号升级到 RBAC 后也要拿到管理员角色；已是 ADMIN 时 INSERT IGNORE 无副作用。
        repository.insertUserRoleIfAbsent(sub, ROLE_ADMIN);
    }

    /** 只给「完全无角色」的存量账号补 USER，不覆盖任何已有角色配置。 */
    private void backfillUserRole() {
        for (String sub : repository.listSubsWithoutRoles()) {
            repository.insertUserRoleIfAbsent(sub, ROLE_USER);
        }
    }

    /** 管理员默认具备发版轨迹角色；INSERT IGNORE 不会覆盖手工增删。 */
    private void backfillReleaseTrackForAdmins() {
        for (String sub : repository.listSubsByRole(ROLE_ADMIN)) {
            repository.insertUserRoleIfAbsent(sub, ROLE_RELEASE_TRACK);
        }
    }

    /** 管理员默认具备资源分发与系统配置两个业务角色，从而拥有全部菜单权限。 */
    private void backfillAdminBusinessRoles() {
        for (String sub : repository.listSubsByRole(ROLE_ADMIN)) {
            repository.insertUserRoleIfAbsent(sub, ROLE_RESOURCE_MANAGER);
            repository.insertUserRoleIfAbsent(sub, ROLE_SYSTEM_CONFIG);
        }
    }

    /** 管理员默认具备反馈管理角色；INSERT IGNORE 不覆盖手工增删。 */
    private void backfillFeedbackManagerForAdmins() {
        for (String sub : repository.listSubsByRole(ROLE_ADMIN)) {
            repository.insertUserRoleIfAbsent(sub, ROLE_FEEDBACK_MANAGER);
        }
    }

    /** 管理员默认具备配方管理角色；INSERT IGNORE 不覆盖手工增删。 */
    private void backfillRecipeManagerForAdmins() {
        for (String sub : repository.listSubsByRole(ROLE_ADMIN)) {
            repository.insertUserRoleIfAbsent(sub, ROLE_RECIPE_MANAGER);
        }
    }

    /** 管理员默认具备工作台管理角色；INSERT IGNORE 不覆盖手工增删。 */
    private void backfillWorkspaceManagerForAdmins() {
        for (String sub : repository.listSubsByRole(ROLE_ADMIN)) {
            repository.insertUserRoleIfAbsent(sub, ROLE_WORKSPACE_MANAGER);
        }
    }

    /**
     * 内置角色的默认权限映射：只在「该角色尚无任何权限」时初始化。
     * 管理员后续手工增删角色权限属于配置，服务重启不会被重新覆盖。
     */
    private void seedRolePermissions() {
        List<String> codes = repository.listPermissionCodes();
        if (codes.isEmpty()) {
            return;
        }
        if (repository.countRolePermissions(ROLE_ADMIN) == 0) {
            for (String code : codes) {
                repository.insertRolePermissionIfAbsent(ROLE_ADMIN, code);
            }
        }
        if (repository.countRolePermissions(ROLE_USER) == 0) {
            for (String code : USER_PERMISSIONS) {
                if (codes.contains(code)) {
                    repository.insertRolePermissionIfAbsent(ROLE_USER, code);
                }
            }
        }
        if (repository.countRolePermissions(ROLE_RELEASE_TRACK) == 0) {
            for (String code : RELEASE_TRACK_PERMISSIONS) {
                if (codes.contains(code)) {
                    repository.insertRolePermissionIfAbsent(ROLE_RELEASE_TRACK, code);
                }
            }
        }
        if (repository.countRolePermissions(ROLE_RESOURCE_MANAGER) == 0) {
            for (String code : RESOURCE_MANAGER_PERMISSIONS) {
                if (codes.contains(code)) {
                    repository.insertRolePermissionIfAbsent(ROLE_RESOURCE_MANAGER, code);
                }
            }
        }
        if (repository.countRolePermissions(ROLE_SYSTEM_CONFIG) == 0) {
            for (String code : SYSTEM_CONFIG_PERMISSIONS) {
                if (codes.contains(code)) {
                    repository.insertRolePermissionIfAbsent(ROLE_SYSTEM_CONFIG, code);
                }
            }
        }
        if (repository.countRolePermissions(ROLE_FEEDBACK_MANAGER) == 0) {
            for (String code : FEEDBACK_MANAGER_PERMISSIONS) {
                if (codes.contains(code)) {
                    repository.insertRolePermissionIfAbsent(ROLE_FEEDBACK_MANAGER, code);
                }
            }
        }
        if (repository.countRolePermissions(ROLE_RECIPE_MANAGER) == 0) {
            for (String code : RECIPE_MANAGER_PERMISSIONS) {
                if (codes.contains(code)) {
                    repository.insertRolePermissionIfAbsent(ROLE_RECIPE_MANAGER, code);
                }
            }
        }
        if (repository.countRolePermissions(ROLE_WORKSPACE_MANAGER) == 0) {
            for (String code : WORKSPACE_MANAGER_PERMISSIONS) {
                if (codes.contains(code)) {
                    repository.insertRolePermissionIfAbsent(ROLE_WORKSPACE_MANAGER, code);
                }
            }
        }
    }
}
