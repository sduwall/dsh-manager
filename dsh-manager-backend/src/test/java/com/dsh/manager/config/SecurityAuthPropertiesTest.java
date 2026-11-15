package com.dsh.manager.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 确认 application.yml 的冷启动兜底清单与管控端 client 能真正绑定到配置类（不依赖 DB/Redis）。
 * 运行时放行清单不在这里，而在通用配置表（见 AuthPermitPaths / AuthFilterTest）。
 */
class SecurityAuthPropertiesTest {

    @Test
    void applicationYmlBindsFallbackExemptionListAndConsoleClients() throws Exception {
        YamlPropertySourceLoader loader = new YamlPropertySourceLoader();
        List<PropertySource<?>> sources = loader.load("application", new ClassPathResource("application.yml"));
        StandardEnvironment env = new StandardEnvironment();
        sources.forEach(source -> env.getPropertySources().addLast(source));

        SecurityAuthProperties props = Binder.get(env)
                .bind("security.auth", Bindable.of(SecurityAuthProperties.class))
                .orElseGet(SecurityAuthProperties::new);

        // 冷启动兜底默认零豁免（运行时清单在 tbl_dict.authPermitAllPaths）；管控端 client 默认只有 SPA
        assertEquals(List.of(), props.getPermitAllPaths());
        assertEquals(List.of("dsh-manager-console"), props.getConsoleClientIds());
    }

    @Test
    void javaDefaultsAreZeroExemption() {
        // 代码里不硬编码任何豁免路径：yml 缺失时是「全部要鉴权」的安全兜底
        assertEquals(List.of(), new SecurityAuthProperties().getPermitAllPaths());
    }
}
