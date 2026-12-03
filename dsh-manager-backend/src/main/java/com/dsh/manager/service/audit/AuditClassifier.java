package com.dsh.manager.service.audit;

import java.util.Locale;

/**
 * 审计的「模块 / 动作」归类：纯函数，便于单元测试。
 *
 * <p>不要求每个接口写注解——按 URI 与方法推导，新增管理接口自动被归类（漏写注解
 * 就等于漏审计，这种设计不允许再出现）。
 */
public final class AuditClassifier {

    private AuditClassifier() {
    }

    /** 取 {@code /api/v1/<module>/...} 的第一段；取不到返回 "unknown"。 */
    public static String module(String uri) {
        if (uri == null) {
            return "unknown";
        }
        String path = uri;
        int q = path.indexOf('?');
        if (q >= 0) {
            path = path.substring(0, q);
        }
        String[] parts = path.split("/");
        // 期望 /api/v1/module/...；非该前缀时退回最后一段之前的部分
        if (parts.length >= 4 && "api".equals(parts[1])) {
            return parts[3].toLowerCase(Locale.ROOT);
        }
        return "unknown";
    }

    public static String moduleLabel(String module) {
        return switch (module == null ? "" : module) {
            case "plugin" -> "插件";
            case "skill" -> "技能";
            case "recipe" -> "配方";
            case "workspace" -> "工作台";
            case "workspace-role" -> "工作台角色";
            case "model" -> "模型";
            case "release" -> "发版";
            case "app-package" -> "客户端安装包";
            case "user" -> "用户";
            case "role" -> "角色";
            case "permission" -> "权限";
            case "menu" -> "菜单";
            case "general-setting" -> "通用配置";
            case "config-sync" -> "配置同步";
            case "rate-limit" -> "限流";
            case "api-rate-limit" -> "限流";
            case "feedback" -> "用户反馈";
            case "track" -> "埋点";
            case "capability" -> "能力分析";
            case "compat" -> "版本兼容";
            case "compat-fix" -> "版本修正工单";
            case "auth" -> "登录鉴权";
            case "centrifugo" -> "实时通道";
            default -> module;
        };
    }

    /**
     * 由 HTTP 方法 + 路径推导动作。语义动作优先（上架/下架/上传/审核/生效），
     * 其余按方法归类，保证任何变更接口都有一个明确动作，而不是笼统的“操作”。
     */
    public static String action(String method, String uri) {
        String m = method == null ? "" : method.toUpperCase(Locale.ROOT);
        String path = uri == null ? "" : uri.toLowerCase(Locale.ROOT);
        if ("DELETE".equals(m)) {
            return "DELETE";
        }
        if ("PUT".equals(m) || "PATCH".equals(m)) {
            return "UPDATE";
        }
        if ("POST".equals(m)) {
            if (path.contains("/unpublish") || path.contains("/offline") || path.contains("/disable")) {
                return "UNPUBLISH";
            }
            if (path.contains("/publish") || path.contains("/online") || path.contains("/enable")) {
                return "PUBLISH";
            }
            if (path.contains("/upload")) {
                return "UPLOAD";
            }
            if (path.contains("/review") || path.contains("/approve") || path.contains("/reject")) {
                return "REVIEW";
            }
            if (path.contains("/apply") || path.contains("/retry")) {
                return "APPLY";
            }
            return "CREATE";
        }
        return "OPERATE";
    }

    public static String actionLabel(String action) {
        return switch (action == null ? "" : action) {
            case "CREATE" -> "新增";
            case "UPDATE" -> "更新";
            case "DELETE" -> "删除";
            case "PUBLISH" -> "上架";
            case "UNPUBLISH" -> "下架";
            case "UPLOAD" -> "上传";
            case "REVIEW" -> "审核";
            case "APPLY" -> "生效";
            default -> "操作";
        };
    }
}
