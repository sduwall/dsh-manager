package com.dsh.manager.exception;

/**
 * 会话不存在异常（HEARTBEAT/CLOSE 找不到对应会话且未补建），返回 40401。
 */
public class SessionNotFoundException extends BizException {

    public SessionNotFoundException() {
        super(ErrorCode.SESSION_NOT_FOUND);
    }

    public SessionNotFoundException(String message) {
        super(ErrorCode.SESSION_NOT_FOUND, message);
    }
}
