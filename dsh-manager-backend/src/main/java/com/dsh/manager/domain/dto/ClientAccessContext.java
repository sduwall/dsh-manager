package com.dsh.manager.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 客户端上报的访问上下文，用于目录可见性与下载准入判定。
 *
 * <p>五个维度与管控端配置的访问条件类型一一对应：
 * MAC / IP / USER / TENANT / WORKSPACE。全部由客户端自报（软管控），
 * 服务端不做可信背书——目的是精细化运营准入，而非安全边界。
 *
 * <p>任一维度为空表示客户端未提供该信息；判定该维度条件时视为「不命中」。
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

    /** 根据条件类型取对应维度的值；未知类型返回 null。 */
    public String valueOf(String type) {
        if (type == null) {
            return null;
        }
        return switch (type.trim().toUpperCase()) {
            case "MAC" -> mac;
            case "IP" -> ip;
            case "USER" -> user;
            case "TENANT" -> tenant;
            case "WORKSPACE" -> workspace;
            default -> null;
        };
    }

    /** 全部维度均为空（客户端未上报任何上下文）。 */
    public boolean isEmpty() {
        return blank(mac) && blank(ip) && blank(user) && blank(tenant) && blank(workspace);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
