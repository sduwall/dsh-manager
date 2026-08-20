package com.dsh.manager.exception;

/**
 * 鉴权异常（API Key/Token 缺失或无效），返回 40101。
 */
public class AuthException extends BizException {

    public AuthException() {
        super(ErrorCode.AUTH_FAILED);
    }

    public AuthException(String message) {
        super(ErrorCode.AUTH_FAILED, message);
    }
}
