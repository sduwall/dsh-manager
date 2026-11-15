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
    private static final List<String> USER_PERMISSIONS = List.of(
            "user:register", "user:read:self", "user:update:self");

    @EventListener(ApplicationReadyEvent.class)
    public void initialize() throws Exception {
        keyManager.active();
        seedRolePermissions();
        backfillUserRole();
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
    }
}
