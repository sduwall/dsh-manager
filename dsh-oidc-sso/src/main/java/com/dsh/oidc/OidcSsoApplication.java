package com.dsh.oidc;

import com.dsh.oidc.config.OidcProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 独立的 OIDC Provider。只暴露标准端点，消费方仅依赖 issuer + client_id + discovery，
 * 因此开源后可直接换成 Keycloak / dex / Spring Authorization Server 等任意兼容实现。
 */
@SpringBootApplication
@EnableConfigurationProperties(OidcProperties.class)
@EnableScheduling
public class OidcSsoApplication {

    public static void main(String[] args) {
        SpringApplication.run(OidcSsoApplication.class, args);
    }
}
