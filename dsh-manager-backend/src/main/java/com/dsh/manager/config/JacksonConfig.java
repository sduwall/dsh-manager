package com.dsh.manager.config;

import com.dsh.manager.common.LenientLocalDateTimeParser;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.format.FormatterRegistry;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 时间格式全局配置。
 *
 * <p>入参（宽松）：JSON 请求体与 GET query/path 参数均同时接受
 * {@code yyyy-MM-dd HH:mm:ss} 与 ISO 的 {@code yyyy-MM-ddTHH:mm:ss}（秒后小数可选）。
 *
 * <p>出参（严格）：统一序列化为 {@code yyyy-MM-dd HH:mm:ss}；
 * 字段上显式标注 {@code @JsonFormat} 的（如毫秒精度的 serverTime）以字段注解为准。
 */
@Configuration
public class JacksonConfig implements WebMvcConfigurer {

    private static final DateTimeFormatter OUTPUT_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 注册 LocalDateTime 的宽松反序列化与统一序列化。 */
    @Bean
    public SimpleModule lenientLocalDateTimeModule() {
        SimpleModule module = new SimpleModule("lenientLocalDateTimeModule");
        module.addDeserializer(LocalDateTime.class, new JsonDeserializer<>() {
            @Override
            public LocalDateTime deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
                return LenientLocalDateTimeParser.parse(p.getText());
            }
        });
        module.addSerializer(LocalDateTime.class, new LocalDateTimeSerializer(OUTPUT_FORMATTER));
        return module;
    }

    /** GET query/path 参数的时间转换（未标注 {@code @DateTimeFormat} 时生效）。 */
    @Override
    public void addFormatters(@NonNull FormatterRegistry registry) {
        registry.addConverter(new Converter<String, LocalDateTime>() {
            @Override
            public LocalDateTime convert(@NonNull String source) {
                return LenientLocalDateTimeParser.parse(source);
            }
        });
    }
}
