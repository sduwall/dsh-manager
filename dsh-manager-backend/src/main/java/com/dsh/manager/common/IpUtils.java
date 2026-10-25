package com.dsh.manager.common;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;

/**
 * IP 校验工具（IPv4/IPv6，列宽按 IPv6 最长 45 字符）。
 *
 * <p>使用 {@link InetAddress#getByName(String)} 解析后判断地址类型；
 * 对合法 IP 字符串不会触发 DNS 查询。
 */
@Slf4j
public final class IpUtils {

    /** IPv6 字符串最长 45 字符（含 IPv4 映射地址）。 */
    public static final int MAX_IP_LENGTH = 45;

    private IpUtils() {}

    /**
     * 校验 IP 是否合法 IPv4/IPv6。
     *
     * @param ip 待校验 IP
     * @return true 合法
     */
    public static boolean isValid(String ip) {
        if (ip == null || ip.isEmpty() || ip.length() > MAX_IP_LENGTH) {
            return false;
        }
        // 简单字符过滤，避免特殊字符触发异常
        if (!ip.matches("^[0-9a-fA-F.:]+$")) {
            return false;
        }
        try {
            InetAddress addr = InetAddress.getByName(ip);
            return addr instanceof Inet4Address || addr instanceof Inet6Address;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 解析客户端 IP（前端集群经 Nginx 反代，优先取 {@code X-Forwarded-For} 首段）。
     *
     * <p>用于意见反馈的提交端 IP 记录（审计追溯），解析失败返回 {@code null}，不影响主流程。
     *
     * @param request 当前请求，允许为 null（单元测试/非 Web 场景）
     * @return 客户端 IP；无法获取时返回 null
     */
    public static String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            String first = xff.split(",")[0].trim();
            if (isValid(first)) {
                return first;
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank() && isValid(realIp.trim())) {
            return realIp.trim();
        }
        String remote = request.getRemoteAddr();
        if (remote == null || remote.isBlank()) {
            return null;
        }
        return remote.length() > MAX_IP_LENGTH ? remote.substring(0, MAX_IP_LENGTH) : remote;
    }
}
