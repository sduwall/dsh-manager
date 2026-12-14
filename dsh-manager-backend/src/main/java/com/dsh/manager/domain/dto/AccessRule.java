package com.dsh.manager.domain.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 能力访问条件（存于目录表 {@code access_rule} 字段的 JSON 结构）。
 *
 * <pre>{@code
 * {
 *   "logic": "AND",                                   // AND | OR，多维度条件之间的组合关系
 *   "conditions": [
 *     {"type": "MAC",       "values": ["AA:BB:CC:DD:EE:FF"]},
 *     {"type": "IP",        "values": ["192.168.1.10"]},
 *     {"type": "USER",      "values": ["zhangsan", "sub-123"]},
 *     {"type": "TENANT",    "values": ["tenant-a"]},
 *     {"type": "WORKSPACE", "values": ["wall-web"]},
 *     {"type": "GROUP",     "values": ["rd-team"]},
 *     {"type": "ROLE",      "values": ["RESOURCE_MANAGER"]}
 *   ]
 * }
 * }</pre>
 *
 * <p>语义：
 * <ul>
 *   <li>规则为空 / 解析失败 / 无有效条件 → 不限制（全部可见可用），向后兼容（默认不限制）；</li>
 *   <li>同一维度 values 内多值 = OR，命中任一即可（大小写不敏感、忽略首尾空格）；</li>
 *   <li>维度之间按 {@link #logic} 组合：AND 需全部命中，OR 任一命中；</li>
 *   <li>客户端未提供某维度的值时，该维度视为不命中（AND 下会拒绝，OR 下不影响其他维度）；</li>
 *   <li>GROUP / ROLE 由管控端按登录身份解析（分组表 + token roles），客户端无法自报伪造；
 *       USER 同时接受客户端用户名、token 用户名与 sub。</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class AccessRule {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /** 维度之间的组合逻辑：AND（默认）/ OR。 */
    private String logic;

    private List<AccessCondition> conditions;

    /** 单个维度的条件：类型 + 允许值列表。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AccessCondition {
        private String type;
        private List<String> values;
    }

    /**
     * 解析目录表里的 access_rule JSON。空串 / null / 非法 JSON 一律返回「不限制」的规则对象，
     * 避免脏数据导致整个市场不可用。
     */
    public static AccessRule parse(String json) {
        AccessRule unrestricted = AccessRule.builder()
                .logic("AND")
                .conditions(Collections.emptyList())
                .build();
        if (json == null || json.isBlank()) {
            return unrestricted;
        }
        try {
            AccessRule rule = MAPPER.readValue(json, AccessRule.class);
            if (rule == null) {
                return unrestricted;
            }
            if (rule.getConditions() == null) {
                rule.setConditions(new ArrayList<>());
            }
            return rule;
        } catch (JsonProcessingException e) {
            return unrestricted;
        }
    }

    /** 序列化为存入目录表的 JSON 字符串；null 规则返回空串（不限制）。 */
    public static String toJson(AccessRule rule) {
        if (rule == null) {
            return "";
        }
        try {
            return MAPPER.writeValueAsString(rule);
        } catch (JsonProcessingException e) {
            return "";
        }
    }

    /**
     * 判定客户端是否满足本规则。规则不限制时恒为 true。
     *
     * @param ctx 客户端上报的上下文；为 null 时仅当规则不限制才通过
     */
    public boolean matches(ClientAccessContext ctx) {
        List<AccessCondition> active = activeConditions();
        if (active.isEmpty()) {
            // 没有任何有效条件 → 不限制
            return true;
        }
        if (ctx == null) {
            return false;
        }
        boolean or = "OR".equalsIgnoreCase(logic == null ? "" : logic.trim());
        boolean anyHit = false;
        for (AccessCondition c : active) {
            boolean hit = dimensionHit(c, ctx);
            if (or) {
                if (hit) {
                    return true;
                }
            } else if (!hit) {
                // AND：任一维度不满足即拒绝
                return false;
            }
            anyHit |= hit;
        }
        // OR 走到这里说明一个都没命中；AND 走到这里说明全部命中
        return !or || anyHit;
    }

    /** 仅保留 type 合法且 values 非空的条件。 */
    private List<AccessCondition> activeConditions() {
        List<AccessCondition> out = new ArrayList<>();
        if (conditions == null) {
            return out;
        }
        for (AccessCondition c : conditions) {
            if (c == null || c.getType() == null || c.getType().isBlank()) {
                continue;
            }
            if (!RecognizedType.isValid(c.getType())) {
                continue;
            }
            if (c.getValues() == null || c.getValues().isEmpty()) {
                continue;
            }
            List<String> cleaned = new ArrayList<>();
            for (String v : c.getValues()) {
                if (v != null && !v.isBlank()) {
                    cleaned.add(v.trim());
                }
            }
            if (!cleaned.isEmpty()) {
                c.setValues(cleaned);
                out.add(c);
            }
        }
        return out;
    }

    /** 单个维度是否命中：调用方该维度任一实际值等于任一允许值（大小写不敏感）。 */
    private boolean dimensionHit(AccessCondition c, ClientAccessContext ctx) {
        List<String> actuals = ctx.valuesOf(c.getType());
        if (actuals == null || actuals.isEmpty()) {
            return false;
        }
        for (String actual : actuals) {
            if (actual == null || actual.isBlank()) {
                continue;
            }
            String actualNorm = actual.trim();
            for (String allowed : c.getValues()) {
                if (allowed.equalsIgnoreCase(actualNorm)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 受支持的条件维度。
     *
     * <p>前 5 个由客户端自报（软管控），GROUP / ROLE 由管控端按登录身份解析（强判定）。
     */
    public enum RecognizedType {
        MAC, IP, USER, TENANT, WORKSPACE, GROUP, ROLE;

        public static boolean isValid(String type) {
            if (type == null) {
                return false;
            }
            try {
                valueOf(type.trim().toUpperCase());
                return true;
            } catch (IllegalArgumentException e) {
                return false;
            }
        }
    }
}
