package com.dsh.manager.service.audit;

import com.dsh.manager.common.annotation.ReadOnlyApi;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 只读接口识别：在 Handler 层读取 {@link ReadOnlyApi} 注解，给审计过滤器打「跳过」标记。
 *
 * <p>审计过滤器只拿得到 HTTP 方法，区分不了「POST 查询」和「POST 变更」；拦截器能拿到
 * {@link HandlerMethod}，因此由它负责语义判定，过滤器只负责记录。标记在 afterCompletion
 * 写入，此时过滤器的 finally 块尚未执行，正好读到。
 */
@Component
public class AuditInterceptor implements HandlerInterceptor {

    /** 请求属性：标记本次请求为只读查询，审计过滤器不再落库。 */
    public static final String SKIP_ATTRIBUTE = AuditInterceptor.class.getName() + ".skip";

    @Override
    public void afterCompletion(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                @NonNull Object handler, Exception ex) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return;
        }
        if (isReadOnly(handlerMethod)) {
            request.setAttribute(SKIP_ATTRIBUTE, Boolean.TRUE);
        }
    }

    /** 方法或 Controller 类上任一处标注即视为只读。 */
    static boolean isReadOnly(HandlerMethod handlerMethod) {
        return handlerMethod.getMethodAnnotation(ReadOnlyApi.class) != null
                || handlerMethod.getBeanType().isAnnotationPresent(ReadOnlyApi.class);
    }
}
