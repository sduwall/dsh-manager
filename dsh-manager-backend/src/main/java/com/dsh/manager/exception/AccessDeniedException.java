package com.dsh.manager.exception;

/** 权限不足（40301）：身份有效但缺少该接口要求的权限点。 */
public class AccessDeniedException extends BizException {

    public AccessDeniedException(String message) {
        super(ErrorCode.FORBIDDEN, message);
    }
}
