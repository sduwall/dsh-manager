package com.dsh.manager.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link DshVersionRange} 的解析与交集判定。 */
class DshVersionRangeTest {

    @Test
    void anyRangeAcceptsEverything() {
        assertTrue(DshVersionRange.ANY.accepts("0.2.2-rc.5"));
        assertTrue(DshVersionRange.parse("*").accepts("1.0.0"));
        assertTrue(DshVersionRange.parse("  ").isAny());
    }

    @Test
    void prereleaseComparesBelowSameRelease() {
        DshVersionRange range = DshVersionRange.parse(">=0.2.0-rc.2 <0.3.0");
        assertTrue(range.accepts("0.2.0-rc.2"));
        assertTrue(range.accepts("0.2.2-rc.5"));
        assertTrue(range.accepts("0.2.9"));
        assertFalse(range.accepts("0.3.0"), "上界不包含 0.3.0");
        assertFalse(range.accepts("0.2.0-rc.1"), "rc.1 低于 rc.2");
        // 有 prerelease 的版本小于同号正式版本。
        assertTrue(DshVersionRange.parse("<0.2.2").accepts("0.2.2-rc.5"));
    }

    @Test
    void caretAndTildeExpandToHalfOpenInterval() {
        DshVersionRange caret = DshVersionRange.parse("^0.2.0");
        assertTrue(caret.accepts("0.2.5"));
        assertFalse(caret.accepts("0.3.0"));

        DshVersionRange tilde = DshVersionRange.parse("~0.2.0");
        assertTrue(tilde.accepts("0.2.9"));
        assertFalse(tilde.accepts("0.3.0"));
    }

    @Test
    void exactVersionAcceptOnlyItself() {
        DshVersionRange range = DshVersionRange.parse("0.2.2-rc.5");
        assertTrue(range.accepts("0.2.2-rc.5"));
        assertFalse(range.accepts("0.2.2-rc.4"));
        assertFalse(range.accepts("0.2.2"));
    }

    @Test
    void intersectionReportsOverlapOrNull() {
        DshVersionRange a = DshVersionRange.parse(">=0.2.0 <0.3.0");
        DshVersionRange b = DshVersionRange.parse(">=0.2.2-rc.5");
        DshVersionRange overlap = a.intersection(b);
        assertNotNull(overlap);
        assertEquals(">=0.2.2-rc.5 <0.3.0", overlap.toString());

        DshVersionRange disjoint = a.intersection(DshVersionRange.parse(">=0.3.0"));
        assertNull(disjoint);
        assertFalse(a.intersects(DshVersionRange.parse(">=0.3.0")));
        assertTrue(a.intersects(DshVersionRange.ANY));
    }

    @Test
    void touchingBoundsWithoutInclusivePointAreEmpty() {
        // 上界 <0.3.0 与下界 >=0.3.0 只在端点相接，但两侧都不含 0.3.0。
        assertNull(DshVersionRange.parse("<0.3.0").intersection(DshVersionRange.parse(">=0.3.0")));
        // 上界 <=0.3.0 与下界 >=0.3.0 在 0.3.0 这一个点上相交。
        assertNotNull(DshVersionRange.parse("<=0.3.0").intersection(DshVersionRange.parse(">=0.3.0")));
    }

    @Test
    void invalidExpressionsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> DshVersionRange.parse(">=abc"));
        // 省略 patch 的写法（0.2）按 npm 习惯视为 0.2.0，不报错。
        assertEquals(">=0.2.0 <=0.2.0", DshVersionRange.parse("0.2").toString());
        assertThrows(IllegalArgumentException.class, () -> DshVersionRange.parse(">=0.3.0 <0.2.0"),
                "下界高于上界应判为空区间");
        assertEquals("*", DshVersionRange.parseLenient("<oops").toString(), "读历史脏数据不应抛错");
    }
}
