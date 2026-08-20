package com.dsh.manager.exception;

/**
 * 参数校验异常（必填字段缺失或格式非法），返回 40001。
 */
public class ParamValidateException extends BizException {

    public ParamValidateException(String message) {
        super(ErrorCode.PARAM_INVALID, message);
    }
}
