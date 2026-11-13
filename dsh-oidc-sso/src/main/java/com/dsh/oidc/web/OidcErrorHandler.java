package com.dsh.oidc.web;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class OidcErrorHandler {

    @ExceptionHandler(OidcException.class)
    public ResponseEntity<Map<String, Object>> handle(OidcException error) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", error.getError());
        body.put("error_description", error.getMessage());
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.CACHE_CONTROL, "no-store");
        headers.set(HttpHeaders.PRAGMA, "no-cache");
        if ("invalid_token".equals(error.getError())) {
            // RFC 6750：头值只允许 ASCII，中文 error_description 留在响应体里，
            // 否则 Tomcat 会直接丢弃该响应头。
            headers.set(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"");
        }
        return new ResponseEntity<>(body, headers, HttpStatus.valueOf(error.getStatus()));
    }
}
