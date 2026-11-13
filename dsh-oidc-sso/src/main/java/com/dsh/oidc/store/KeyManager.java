package com.dsh.oidc.store;

import com.dsh.oidc.support.JwtSigner;
import com.dsh.oidc.support.JwtSigner.SigningKey;
import org.springframework.stereotype.Component;

import java.security.PublicKey;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** RSA 签名密钥的生成、持久化与 JWKS 暴露；kid 便于密钥轮换期间新旧令牌并存。 */
@Component
public class KeyManager {

    private final OidcRepository repository;
    private volatile SigningKey active;

    public KeyManager(OidcRepository repository) {
        this.repository = repository;
    }

    public SigningKey active() {
        SigningKey current = active;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (active == null) {
                try {
                    Optional<OidcRepository.KeyRecord> found = repository.findActiveKey();
                    if (found.isPresent()) {
                        OidcRepository.KeyRecord record = found.get();
                        active = new SigningKey(record.kid(),
                                JwtSigner.decodePrivate(record.privateDer()),
                                JwtSigner.decodePublic(record.publicDer()),
                                record.createdAt());
                    } else {
                        SigningKey generated = JwtSigner.generate();
                        repository.insertKey(new OidcRepository.KeyRecord(
                                generated.kid(),
                                JwtSigner.encodePrivate(generated.privateKey()),
                                JwtSigner.encodePublic(generated.publicKey()),
                                true, generated.createdAt()));
                        active = generated;
                    }
                } catch (Exception error) {
                    throw new IllegalStateException("无法初始化 OIDC 签名密钥", error);
                }
            }
            return active;
        }
    }

    public PublicKey publicKey(String kid) {
        if (kid != null) {
            Optional<OidcRepository.KeyRecord> found = repository.findKey(kid);
            if (found.isPresent()) {
                try {
                    return JwtSigner.decodePublic(found.get().publicDer());
                } catch (Exception error) {
                    throw new IllegalStateException("无法解析 kid=" + kid + " 的公钥", error);
                }
            }
        }
        return active().publicKey();
    }

    public Map<String, Object> jwks() {
        List<Map<String, Object>> keys = new ArrayList<>();
        for (OidcRepository.KeyRecord record : repository.listKeys()) {
            try {
                SigningKey key = new SigningKey(record.kid(), null,
                        JwtSigner.decodePublic(record.publicDer()), record.createdAt());
                keys.add(JwtSigner.jwk(key));
            } catch (Exception ignored) {
                // 单条密钥损坏不应导致整个 JWKS 不可用
            }
        }
        if (keys.isEmpty()) {
            keys.add(JwtSigner.jwk(active()));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("keys", keys);
        return body;
    }
}
