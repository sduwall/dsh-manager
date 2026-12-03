package com.dsh.manager.common;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * 从 npm tarball（.tgz）里读出 package.json，推导该包要求的 dsh 运行时版本区间。
 *
 * <p>为什么读这两个包：dsh 安装插件时校验的是插件对
 * {@code @deepseek-ai/dsh-shell-env} / {@code @deepseek-ai/dsh-system-prompt} 的要求
 * （报错里那句 requirements {"@deepseek-ai/dsh-shell-env":"0.2.0-rc.2", ...} 就来自这里）。
 * 同一发布批次的所有 {@code @deepseek-ai/dsh-*} 包版本号一致，所以这两个包的版本号
 * 就是该插件适配的 dsh 运行时版本。
 *
 * <p>因此推导规则：把 package.json 里这两个包的声明（peerDependencies 优先于
 * dependencies）原样搬成区间：精确版本转成 {@code =x.y.z}，本来就是区间的直接沿用；
 * 两者都未声明则返回 {@code *}（不限制，dsh 也不会拦）。
 */
public final class NpmPackageInspector {

    /** dsh 运行时提供、插件据此声明要求的两个包。 */
    private static final String[] RUNTIME_PKGS = {
            "@deepseek-ai/dsh-shell-env",
            "@deepseek-ai/dsh-system-prompt",
    };

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private NpmPackageInspector() {
    }

    /** tarball 里 package.json 的固定路径（npm pack 产物都以 package/ 为根）。 */
    private static final String MANIFEST_ENTRY = "package/package.json";

    /**
     * 从 tarball 字节推导版本区间；读不出 package.json 时返回 {@code null}（调用方按「未知」处理）。
     */
    public static String deriveDshRange(byte[] tgz) {
        String json = readPackageJson(tgz);
        if (json == null) {
            return null;
        }
        return rangeFromManifest(json);
    }

    /** 从 package.json 文本推导区间；无相关声明返回 {@code *}。 */
    public static String rangeFromManifest(String json) {
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (IOException e) {
            return null;
        }
        Map<String, String> specs = new LinkedHashMap<>();
        // 先取 dependencies，再用 peerDependencies 覆盖：peer 才是运行时强约束。
        collect(root.path("dependencies"), specs, false);
        collect(root.path("peerDependencies"), specs, true);

        if (specs.isEmpty()) {
            return "*";
        }
        StringBuilder sb = new StringBuilder();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (String spec : specs.values()) {
            String norm = normalize(spec);
            if (!seen.add(norm)) {
                continue; // 两个运行时包通常同版本，去重后区间更好读
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(norm);
        }
        return sb.toString();
    }

    private static void collect(JsonNode node, Map<String, String> into, boolean override) {
        if (node == null || !node.isObject()) {
            return;
        }
        for (String pkg : RUNTIME_PKGS) {
            JsonNode v = node.get(pkg);
            if (v == null || !v.isTextual()) {
                continue;
            }
            String spec = v.asText().trim();
            if (spec.isEmpty()) {
                continue;
            }
            if (override || !into.containsKey(pkg)) {
                into.put(pkg, spec);
            }
        }
    }

    /** 精确版本转成 {@code =x}；含运算符/通配的写法直接沿用。 */
    private static String normalize(String spec) {
        String s = spec.startsWith("=") ? spec.substring(1).trim() : spec;
        boolean exact = s.matches("\\d+\\.\\d+\\.\\d+(-[0-9A-Za-z.]+)?");
        return exact ? "=" + s : spec;
    }

    /** 解 gzip + 扫 tar 头，定位 package/package.json 并返回其文本。 */
    static String readPackageJson(byte[] tgz) {
        try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(tgz))) {
            byte[] buf = new byte[512];
            while (true) {
                int read = readFully(gz, buf);
                if (read < 512) {
                    return null; // 到文件尾都没找到
                }
                String name = new String(buf, 0, 100, StandardCharsets.UTF_8).replace("\0", "").trim();
                if (name.isEmpty()) {
                    return null; // tar 结束块
                }
                long size = parseOctal(buf, 124, 12);
                if (name.equals(MANIFEST_ENTRY) || name.equals("./package/package.json")) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    long left = size;
                    byte[] chunk = new byte[8192];
                    while (left > 0) {
                        int n = (int) Math.min(chunk.length, left);
                        int got = readFully(gz, chunk, 0, n);
                        if (got <= 0) {
                            break;
                        }
                        out.write(chunk, 0, got);
                        left -= got;
                    }
                    return out.toString(StandardCharsets.UTF_8);
                }
                skip(gz, size);
            }
        } catch (IOException e) {
            return null;
        }
    }

    private static int readFully(java.io.InputStream in, byte[] buf) throws IOException {
        return readFully(in, buf, 0, buf.length);
    }

    private static int readFully(java.io.InputStream in, byte[] buf, int off, int len) throws IOException {
        int total = 0;
        while (total < len) {
            int n = in.read(buf, off + total, len - total);
            if (n < 0) {
                break;
            }
            total += n;
        }
        return total;
    }

    private static long parseOctal(byte[] buf, int off, int len) {
        String s = new String(buf, off, len, StandardCharsets.UTF_8).replace("\0", "").trim();
        if (s.isEmpty()) {
            return 0L;
        }
        try {
            return Long.parseLong(s, 8);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** 跳过一个 entry 的数据区（tar 数据按 512 对齐）。 */
    private static void skip(java.io.InputStream in, long size) throws IOException {
        long padded = (size + 511) / 512 * 512;
        long left = padded;
        byte[] buf = new byte[8192];
        while (left > 0) {
            int n = (int) Math.min(buf.length, left);
            int got = in.read(buf, 0, n);
            if (got < 0) {
                break;
            }
            left -= got;
        }
    }
}
