package com.dsh.manager.service.push;

import com.dsh.manager.config.CentrifugoProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class CentrifugoConfigWriterTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private static class Secrets implements CentrifugoSecretProvider {
        String api = "api-A";
        String hmac = "hmac-A-secret-32bytes-long-enough!";
        String prev = "";
        long prevUntil = 0L;

        @Override public String apiKey() { return api; }
        @Override public String hmacSecret() { return hmac; }
        @Override public String previousHmacSecret() { return prev; }
        @Override public long previousHmacValidUntil() { return prevUntil; }
    }

    private CentrifugoProperties props(Path file) {
        CentrifugoProperties p = new CentrifugoProperties();
        p.setEnabled(true);
        p.setConfigFile(file.toString());
        p.setHmacRotationOverlap(Duration.ofHours(24));
        return p;
    }

    @Test
    void writesHmacAndApiKeyIntoConfigFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.json");
        CentrifugoConfigWriter writer = new CentrifugoConfigWriter(props(file), new Secrets(), mapper);

        assertTrue(writer.writeOnce());
        JsonNode json = mapper.readTree(Files.readString(file, StandardCharsets.UTF_8));
        Secrets s = new Secrets();
        assertEquals(s.hmac, json.at("/client/token/hmac_secret_key").asText());
        assertEquals(s.api, json.at("/http_api/key").asText());
    }

    @Test
    void writesNamespaceAndOriginsForColonChannel(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.json");
        CentrifugoConfigWriter writer = new CentrifugoConfigWriter(props(file), new Secrets(), mapper);

        assertTrue(writer.writeOnce());
        JsonNode json = mapper.readTree(Files.readString(file, StandardCharsets.UTF_8));
        // 默认频道 dsh:capability:catalog 的 namespace 是 dsh，必须显式声明，
        // 否则携带 channels claim 的连接会收到 unknown channel(102)。
        assertEquals("dsh", json.at("/channel/namespaces/0/name").asText());
        assertTrue(json.at("/channel/namespaces/0/allow_subscribe_for_client").asBoolean());
        assertTrue(json.at("/client/allowed_origins").isArray());
        assertTrue(json.at("/client/allowed_origins").size() > 0);
    }

    @Test
    void noColonChannelUsesWithoutNamespace(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.json");
        CentrifugoProperties p = props(file);
        p.setChannel("catalog");
        CentrifugoConfigWriter writer = new CentrifugoConfigWriter(p, new Secrets(), mapper);

        assertTrue(writer.writeOnce());
        JsonNode json = mapper.readTree(Files.readString(file, StandardCharsets.UTF_8));
        assertTrue(json.at("/channel/without_namespace/allow_subscribe_for_client").asBoolean());
        // 通知频道（notices:all / notices:u: / notices:c:）与目录频道无关，始终要声明 notices namespace。
        boolean noticesDeclared = false;
        for (JsonNode ns : json.at("/channel/namespaces")) {
            if ("notices".equals(ns.at("/name").asText())) {
                noticesDeclared = true;
                assertTrue(ns.at("/allow_subscribe_for_client").asBoolean());
            }
        }
        assertTrue(noticesDeclared);
    }

    @Test
    void rotationWritesPreviousKeyWithOverlap(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.json");
        Secrets s = new Secrets();
        CentrifugoConfigWriter writer = new CentrifugoConfigWriter(props(file), s, mapper);

        // 首次写入旧密钥
        writer.writeOnce();
        // 轮换到新密钥；未手填 previous 时自动带入上一把并给重叠期
        s.hmac = "hmac-B-secret-32bytes-long-enough!";
        assertTrue(writer.writeOnce());

        JsonNode json = mapper.readTree(Files.readString(file, StandardCharsets.UTF_8));
        assertEquals(s.hmac, json.at("/client/token/hmac_secret_key").asText());
        assertEquals("hmac-A-secret-32bytes-long-enough!", json.at("/client/token/hmac_previous_secret_key").asText());
        long until = json.at("/client/token/hmac_previous_secret_key_valid_until").asLong();
        assertTrue(until > Instant.now().getEpochSecond());
    }

    @Test
    void explicitPreviousTakesPrecedence(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("config.json");
        Secrets s = new Secrets();
        s.prev = "manual-previous-key";
        s.prevUntil = Instant.now().getEpochSecond() + 3600;
        CentrifugoConfigWriter writer = new CentrifugoConfigWriter(props(file), s, mapper);

        writer.writeOnce();
        JsonNode json = mapper.readTree(Files.readString(file, StandardCharsets.UTF_8));
        assertEquals("manual-previous-key", json.at("/client/token/hmac_previous_secret_key").asText());
        assertEquals(s.prevUntil, json.at("/client/token/hmac_previous_secret_key_valid_until").asLong());
    }

    @Test
    void unchangedSecretsSkipWrite(@TempDir Path dir) {
        Path file = dir.resolve("config.json");
        CentrifugoConfigWriter writer = new CentrifugoConfigWriter(props(file), new Secrets(), mapper);

        assertTrue(writer.writeOnce());
        assertFalse(writer.writeOnce(), "相同内容不应重复写，避免触发 Centrifugo 无谓重建");
    }

    @Test
    void disabledWriterIsNoOp(@TempDir Path dir) {
        Path file = dir.resolve("config.json");
        CentrifugoProperties p = props(file);
        p.setEnabled(false);
        CentrifugoConfigWriter writer = new CentrifugoConfigWriter(p, new Secrets(), mapper);

        assertFalse(writer.writeOnce());
        assertFalse(Files.exists(file));
    }
}
