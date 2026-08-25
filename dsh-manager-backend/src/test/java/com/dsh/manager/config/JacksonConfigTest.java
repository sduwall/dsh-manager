package com.dsh.manager.config;

import com.dsh.manager.domain.dto.ReportRequest;
import com.dsh.manager.domain.entity.ClientSessionReportLog;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 时间格式兼容测试：入参宽松（空格/ISO T/可选毫秒），出参统一空格格式。
 */
class JacksonConfigTest {

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JacksonConfig().lenientLocalDateTimeModule());

    @Test
    void 反序列化_空格分隔格式() throws Exception {
        ReportRequest req = mapper.readValue(
                "{\"loginTime\":\"2026-08-19 10:10:01\"}", ReportRequest.class);
        assertThat(req.getLoginTime()).isEqualTo(LocalDateTime.of(2026, 8, 19, 10, 10, 1));
    }

    @Test
    void 反序列化_ISO_T分隔格式() throws Exception {
        ReportRequest req = mapper.readValue(
                "{\"loginTime\":\"2026-08-19T10:10:01\"}", ReportRequest.class);
        assertThat(req.getLoginTime()).isEqualTo(LocalDateTime.of(2026, 8, 19, 10, 10, 1));
    }

    @Test
    void 反序列化_带毫秒的两种格式() throws Exception {
        ReportRequest spaced = mapper.readValue(
                "{\"reportTime\":\"2026-08-19 10:10:01.123\"}", ReportRequest.class);
        ReportRequest iso = mapper.readValue(
                "{\"reportTime\":\"2026-08-19T10:10:01.123456\"}", ReportRequest.class);
        assertThat(spaced.getReportTime()).isEqualTo(LocalDateTime.of(2026, 8, 19, 10, 10, 1, 123_000_000));
        assertThat(iso.getReportTime()).isEqualTo(LocalDateTime.of(2026, 8, 19, 10, 10, 1, 123_456_000));
    }

    @Test
    void 反序列化_非法格式抛异常() {
        assertThatThrownBy(() -> mapper.readValue(
                "{\"loginTime\":\"2026/08/19 10:10:01\"}", ReportRequest.class))
                .isInstanceOf(Exception.class);
    }

    @Test
    void 序列化_统一输出空格格式() throws Exception {
        ReportRequest req = new ReportRequest();
        req.setLoginTime(LocalDateTime.of(2026, 8, 19, 10, 10, 1));
        assertThat(mapper.writeValueAsString(req)).contains("\"loginTime\":\"2026-08-19 10:10:01\"");
    }

    @Test
    void 序列化_字段级注解保留毫秒精度() throws Exception {
        ClientSessionReportLog log = new ClientSessionReportLog();
        log.setServerTime(LocalDateTime.of(2026, 8, 19, 10, 10, 1, 123_000_000));
        assertThat(mapper.writeValueAsString(log)).contains("\"serverTime\":\"2026-08-19 10:10:01.123\"");
    }
}
