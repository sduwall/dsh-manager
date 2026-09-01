package com.dsh.manager.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 版本号比较工具测试：semver 语义、v 前缀、缺失段、预发布后缀。
 */
class VersionCompareUtilTest {

    @Test
    void compare_数字段逐段比较() {
        assertThat(VersionCompareUtil.compare("0.3.10", "0.3.9")).isPositive();
        assertThat(VersionCompareUtil.compare("0.3.9", "0.3.10")).isNegative();
        assertThat(VersionCompareUtil.compare("1.0.0", "0.9.9")).isPositive();
        assertThat(VersionCompareUtil.compare("0.3.10", "0.3.10")).isZero();
    }

    @Test
    void compare_前导v与缺失段_按0补齐() {
        assertThat(VersionCompareUtil.compare("v1.2", "1.2.0")).isZero();
        assertThat(VersionCompareUtil.compare("1.2", "1.2.1")).isNegative();
    }

    @Test
    void compare_正式版高于预发布() {
        assertThat(VersionCompareUtil.compare("1.0.0", "1.0.0-beta")).isPositive();
        assertThat(VersionCompareUtil.compare("1.0.0-alpha", "1.0.0-beta")).isNegative();
    }

    @Test
    void compare_空值与null_不抛异常() {
        assertThat(VersionCompareUtil.compare(null, "1.0.0")).isNegative();
        assertThat(VersionCompareUtil.compare("1.0.0", null)).isPositive();
        assertThat(VersionCompareUtil.compare("", "")).isZero();
    }

    @Test
    void isValid_合法与非法版本号() {
        assertThat(VersionCompareUtil.isValid("0.3.10")).isTrue();
        assertThat(VersionCompareUtil.isValid("v1.2")).isTrue();
        assertThat(VersionCompareUtil.isValid("1.0.0-beta.1")).isTrue();
        assertThat(VersionCompareUtil.isValid("1.0")).isTrue();

        assertThat(VersionCompareUtil.isValid("1.0.x")).isFalse();
        assertThat(VersionCompareUtil.isValid("版本一")).isFalse();
        assertThat(VersionCompareUtil.isValid(null)).isFalse();
        assertThat(VersionCompareUtil.isValid("")).isFalse();
    }

    @Test
    void normalize_去空格去前导v并转小写() {
        assertThat(VersionCompareUtil.normalize(" V1.2.3 ")).isEqualTo("1.2.3");
        assertThat(VersionCompareUtil.normalize(null)).isEmpty();
    }
}
