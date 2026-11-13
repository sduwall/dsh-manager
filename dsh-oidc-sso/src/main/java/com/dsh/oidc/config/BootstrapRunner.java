package com.dsh.oidc.config;

import com.dsh.oidc.store.KeyManager;
import com.dsh.oidc.store.OidcRepository;
import com.dsh.oidc.support.JwtSigner;
import com.dsh.oidc.support.Passwords;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 启动后确保签名密钥与初始账号就绪。种子一律 INSERT IGNORE，绝不覆盖已有账号。 */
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

    @EventListener(ApplicationReadyEvent.class)
    public void initialize() throws Exception {
        keyManager.active();
        OidcProperties.Bootstrap bootstrap = properties.getBootstrap();
        String username = bootstrap.getUsername();
        String password = bootstrap.getPassword();
        if (!bootstrap.isEnabled() || username == null || username.isBlank()
                || password == null || password.isBlank()) {
            return;
        }
        if (repository.findUserByUsername(username).isPresent()) {
            return;
        }
        String sub = "u-" + JwtSigner.sha256Hex(username).substring(0, 24);
        String hash = Passwords.hash(password);
        int inserted = repository.insertUserIfAbsent(new OidcRepository.SsoUser(
                sub, username, hash, bootstrap.getDisplayName(), bootstrap.getEmail(), true));
        if (inserted > 0) {
            log.info("已创建初始 OIDC 账号: {}（首次登录后请立即修改密码）", username);
        }
    }
}
