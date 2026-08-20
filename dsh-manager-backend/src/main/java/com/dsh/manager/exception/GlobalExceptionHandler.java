package com.dsh.manager.exception;

import com.dsh.manager.common.ApiResult;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理，统一返回 {@link ApiResult}。
 *
 * <p>必填缺失/格式非法 → 40001；鉴权失败 → 40101；会话不存在 → 40401；DB 异常等 → 50001。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 业务异常（含子类 ParamValidateException/AuthException/SessionNotFoundException）。 */
    @ExceptionHandler(BizException.class)
    public ApiResult<Void> handleBizException(BizException e) {
        if (e.getErrorCode() == ErrorCode.INTERNAL_ERROR) {
            log.error("[BizException] 内部错误: {}", e.getMessage(), e);
        } else {
            log.warn("[BizException] code={}, message={}", e.getErrorCode().getCode(), e.getMessage());
        }
        return ApiResult.fail(e.getErrorCode(), e.getMessage());
    }

    /** @RequestBody 参数校验失败。 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiResult<Void> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(fe -> fe.getField() + " " + fe.getDefaultMessage())
                .orElse("参数校验失败");
        log.warn("[ParamInvalid] {}", msg);
        return ApiResult.fail(ErrorCode.PARAM_INVALID, msg);
    }

    /** 表单/对象绑定校验失败。 */
    @ExceptionHandler(BindException.class)
    public ApiResult<Void> handleBindException(BindException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(fe -> fe.getField() + " " + fe.getDefaultMessage())
                .orElse("参数校验失败");
        log.warn("[ParamInvalid] {}", msg);
        return ApiResult.fail(ErrorCode.PARAM_INVALID, msg);
    }

    /** @PathVariable/@RequestParam 校验失败。 */
    @ExceptionHandler(ConstraintViolationException.class)
    public ApiResult<Void> handleConstraintViolation(ConstraintViolationException e) {
        String msg = e.getConstraintViolations().stream()
                .findFirst()
                .map(cv -> cv.getPropertyPath() + " " + cv.getMessage())
                .orElse("参数校验失败");
        log.warn("[ParamInvalid] {}", msg);
        return ApiResult.fail(ErrorCode.PARAM_INVALID, msg);
    }

    /** 请求体缺失或 JSON 格式错误。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ApiResult<Void> handleHttpMessageNotReadable(HttpMessageNotReadableException e) {
        log.warn("[ParamInvalid] 请求体缺失或格式错误: {}", e.getMessage());
        return ApiResult.fail(ErrorCode.PARAM_INVALID, "请求体缺失或格式错误");
    }

    /** 兜底异常。 */
    @ExceptionHandler(Exception.class)
    public ApiResult<Void> handleException(Exception e) {
        log.error("[UnknownException] {}", e.getMessage(), e);
        return ApiResult.fail(ErrorCode.INTERNAL_ERROR);
    }
}
