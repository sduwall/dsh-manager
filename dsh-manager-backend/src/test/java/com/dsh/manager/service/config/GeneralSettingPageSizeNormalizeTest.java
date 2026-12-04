package com.dsh.manager.service.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** 「每页候选行数」入库前的规范化：去重 + 按数值升序。 */
class GeneralSettingPageSizeNormalizeTest {

    @Test
    void sortsAndDedupes() {
        assertEquals("10,20,40,50,100", GeneralSettingService.normalizePageSizeList("10,20,50,100,40"));
        assertEquals("10,30,50", GeneralSettingService.normalizePageSizeList("50, 10，30；10"));
        assertEquals("15,30", GeneralSettingService.normalizePageSizeList("30 15"));
    }

    @Test
    void keepsSingleValueAndTrimsSpaces() {
        assertEquals("10", GeneralSettingService.normalizePageSizeList(" 10 "));
        assertEquals("10,20", GeneralSettingService.normalizePageSizeList("20,10,"));
    }

    @Test
    void rejectsIllegalOrEmpty() {
        assertThrows(IllegalArgumentException.class,
                () -> GeneralSettingService.normalizePageSizeList("10,abc"));
        assertThrows(IllegalArgumentException.class,
                () -> GeneralSettingService.normalizePageSizeList("  "));
    }
}
