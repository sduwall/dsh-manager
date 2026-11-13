package com.dsh.oidc.web;

import com.dsh.oidc.store.KeyManager;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 资源服务按 kid 拉取公钥做本地验签，业务请求无需回调本服务。 */
@RestController
public class JwksController {

    private final KeyManager keyManager;

    public JwksController(KeyManager keyManager) {
        this.keyManager = keyManager;
    }

    @GetMapping("/jwks")
    public ResponseEntity<Map<String, Object>> jwks() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePublic())
                .body(keyManager.jwks());
    }
}
