package com.dsh.manager.common;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 包元信息 → dsh 版本区间：验证「和 dsh 安装时校验同源」的推导口径。
 */
class NpmPackageInspectorTest {

    @Test
    void peerRequirementBecomesExactRange() {
        String json = """
                {"name":"@deepseek-ai/dsh-web-app","version":"0.2.2-rc.5",
                 "peerDependencies":{"@deepseek-ai/dsh-shell-env":"0.2.2-rc.5",
                                     "@deepseek-ai/dsh-system-prompt":"0.2.2-rc.5"}}
                """;
        assertEquals("=0.2.2-rc.5", NpmPackageInspector.rangeFromManifest(json));
    }

    @Test
    void dependencyRequirementAlsoCounts() {
        String json = """
                {"dependencies":{"@deepseek-ai/dsh-shell-env":"^0.2.2-rc.5"}}
                """;
        assertEquals("^0.2.2-rc.5", NpmPackageInspector.rangeFromManifest(json));
    }

    @Test
    void peerOverridesDependencyOnSamePackage() {
        String json = """
                {"dependencies":{"@deepseek-ai/dsh-shell-env":"0.2.0-rc.2"},
                 "peerDependencies":{"@deepseek-ai/dsh-shell-env":"0.2.2-rc.5"}}
                """;
        assertEquals("=0.2.2-rc.5", NpmPackageInspector.rangeFromManifest(json));
    }

    @Test
    void noRequirementMeansNotRestricted() {
        // 实验包（agent-team / schedule-bundle）都不声明这两个包，dsh 也就不会拒。
        String json = """
                {"dependencies":{"@deepseek-ai/dsh-schedule":"0.2.0-rc.2"}}
                """;
        assertEquals("*", NpmPackageInspector.rangeFromManifest(json));
    }

    @Test
    void readsManifestOutOfTarball() throws IOException {
        String json = """
                {"name":"lodash","peerDependencies":{}}
                """;
        assertEquals("*", NpmPackageInspector.deriveDshRange(tgz(json)));
    }

    @Test
    void brokenTarballYieldsNull() {
        assertNull(NpmPackageInspector.deriveDshRange(new byte[]{1, 2, 3}));
    }

    /** 最小 tar（单个 package/package.json + 结束块）再 gzip，模拟 npm pack 产物。 */
    private static byte[] tgz(String manifest) throws IOException {
        byte[] data = manifest.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        byte[] header = new byte[512];
        int nameLen = Math.min(100, "package/package.json".length());
        System.arraycopy("package/package.json".getBytes(StandardCharsets.UTF_8), 0, header, 0, nameLen);
        String sizeOctal = Integer.toOctalString(data.length);
        String padded = "0".repeat(11 - sizeOctal.length()) + sizeOctal;
        System.arraycopy(padded.getBytes(StandardCharsets.UTF_8), 0, header, 124, 11);
        header[156] = '0';
        raw.write(header);
        raw.write(data);
        int pad = (512 - data.length % 512) % 512;
        raw.write(new byte[pad]);
        raw.write(new byte[1024]);

        ByteArrayOutputStream gzBytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(gzBytes)) {
            raw.writeTo(gz);
        }
        return gzBytes.toByteArray();
    }
}
