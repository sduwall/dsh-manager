package com.dsh.manager.service.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 当前请求的真实用户上下文。
 *
 * <p>由 {@link AuthFilter} 在验签通过后写入 request attribute，同一次请求内的
 * Controller / Service / Mapper 均可直接读取，无需层层传参，也不使用 ThreadLocal
 * （避免异步线程残留导致串号）。过滤器在 finally 中清理。
 *
 * <p>未经过 AuthFilter 的内部调用（定时任务、单元测试）拿到 null，
 * {@link #operator()} 会降级为 "system"，不会把假用户名写进审计字段。
 */
public final class AuthContext {

    private static final String ATTRIBUTE = AuthContext.class.getName() + ".principal";

    /**
     * 审计用的一份「不随请求结束清理」的副本。
     *
     * <p>AuthFilter 在 finally 里清理 {@link #ATTRIBUTE}，而审计过滤器在外层、要等业务
     * 返回后才落库，那时上下文已经清空。这里单独留一份只读副本给它用。
     */
    private static final String AUDIT_ATTRIBUTE = AuthContext.class.getName() + ".audit-principal";

    private AuthContext() {
    }

    public static void set(HttpServletRequest request, OidcPrincipal principal) {
        request.setAttribute(ATTRIBUTE, principal);
        request.setAttribute(AUDIT_ATTRIBUTE, principal);
    }

    public static void clear(HttpServletRequest request) {
        request.removeAttribute(ATTRIBUTE);
    }

    public static OidcPrincipal current() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        Object value = attributes.getAttribute(ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        return value instanceof OidcPrincipal principal ? principal : null;
    }

    /** 审计过滤器专用：请求返回后仍能拿到本次请求的登录用户（AuthContext.current 已被清理）。 */
    public static OidcPrincipal auditPrincipal() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        Object value = attributes.getAttribute(AUDIT_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        return value instanceof OidcPrincipal principal ? principal : null;
    }

    /** 保护路径上的请求必定非空；为空说明鉴权被绕过，属于部署错误，直接失败。 */
    public static OidcPrincipal require() {
        OidcPrincipal principal = current();
        if (principal == null) {
            throw new IllegalStateException("当前请求缺少 OIDC 用户上下文，请检查 AuthFilter 的拦截配置");
        }
        return principal;
    }

    /** 给所有「操作人」字段用的统一入口：真实用户名，非 HTTP 请求场景降级 system。 */
    public static String operator() {
        OidcPrincipal principal = current();
        if (principal == null) {
            return "system";
        }
        String name = principal.operatorName();
        return name.isBlank() ? "system" : name;
    }

    /** 审计用的稳定用户标识，非 HTTP 请求场景为空串。 */
    public static String stableId() {
        OidcPrincipal principal = current();
        return principal == null ? "" : principal.stableId();
    }

    /** 供限流/日志解析客户端 IP 时复用（避免各自重复取 Header）。 */
    public static HttpServletRequest request() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        return attributes instanceof ServletRequestAttributes servlet ? servlet.getRequest() : null;
    }
}
