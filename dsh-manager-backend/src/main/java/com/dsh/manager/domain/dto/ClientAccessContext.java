package com.dsh.manager.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 客户端上报的访问上下文，用于目录可见性与下载准入判定。
 *
 * <p>两类维度混在一个对象里：
 * <ul>
 *   <li>客户端自报（软管控）：MAC / IP / USER / TENANT / WORKSPACE，服务端不做可信背书；</li>
 *   <li>服务端身份（强判定）：SUB / GROUP / ROLE，来自 OIDC token 与本机分组表，
 *       客户端无法伪造，用于「指定用户组 / 角色 / 用户可用」这类配置。</li>
 * </ul>
 *
 * <p>任一维度为空表示没有该信息；判定该维度条件时视为「不命中」。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClientAccessContext {

    /** 客户端 MAC 地址（物理网卡规范化形式）。 */
    private String mac;

    /** 客户端 IP（本机局域网地址）。 */
    private String ip;

    /** 客户端登录用户（SSO 用户名；未登录为空）。 */
    private String user;

    /** 用户租户（客户端暂无稳定来源，保留字段以便后续接入）。 */
    private String tenant;

    /** 当前工作台码（普通 profile 模式为空）。 */
    private String workspace;

    /** 服务端身份：OIDC sub（稳定用户标识）。 */
    private String sub;

    /** 服务端身份：preferred_username。 */
    private String username;

    /** 服务端身份：所属用户组编码。 */
    private List<String> groups;

    /** 服务端身份：持有的角色编码。 */
    private List<String> roles;

    /** 根据条件类型取对应维度的值；未知类型返回 null（单值维度语义）。 */
    public String valueOf(String type) {
        List<String> values = valuesOf(type);
        return values.isEmpty() ? null : values.get(0);
    }

    /**
     * 根据条件类型取该维度下调用方实际持有的全部值。
     *
     * <p>USER 同时接受客户端自报用户名、token 用户名与 sub 三者中任一匹配；
     * GROUP / ROLE 为多值维度，取交集判定。
     */
    public List<String> valuesOf(String type) {
        if (type == null) {
            return List.of();
        }
        return switch (type.trim().toUpperCase()) {
            case "MAC" -> single(mac);
            case "IP" -> single(ip);
            case "USER" -> distinct(user, username, sub);
            case "TENANT" -> single(tenant);
            case "WORKSPACE" -> single(workspace);
            case "GROUP" -> list(groups);
            case "ROLE" -> list(roles);
            default -> List.of();
        };
    }

    /** 全部维度均为空（客户端未上报任何上下文，且无登录身份）。 */
    public boolean isEmpty() {
        return blank(mac) && blank(ip) && blank(user) && blank(tenant) && blank(workspace)
                && blank(sub) && blank(username)
                && (groups == null || groups.isEmpty()) && (roles == null || roles.isEmpty());
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static List<String> single(String value) {
        return blank(value) ? List.of() : List.of(value.trim());
    }

    private static List<String> list(List<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (String v : values) {
            if (!blank(v)) {
                out.add(v.trim());
            }
        }
        return new ArrayList<>(out);
    }

    private static List<String> distinct(String... values) {
        Set<String> out = new LinkedHashSet<>();
        for (String v : values) {
            if (!blank(v)) {
                out.add(v.trim());
            }
        }
        return new ArrayList<>(out);
    }
}
