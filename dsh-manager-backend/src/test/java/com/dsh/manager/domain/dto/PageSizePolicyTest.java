package com.dsh.manager.domain.dto;

import com.dsh.manager.exception.ParamValidateException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 单页条数上限：配置驱动 + PageQuery 按新上限校验。 */
class PageSizePolicyTest {

    @AfterEach
    void tearDown() {
        PageSizePolicy.reset();
    }

    @Test
    void defaultMaxIs100() {
        assertEquals(100, PageSizePolicy.DEFAULT_MAX);
        assertEquals(100, PageSizePolicy.max());
    }

    @Test
    void applyReadsConfiguredValue() {
        PageSizePolicy.apply("300");
        assertEquals(300, PageSizePolicy.max());
    }

    @Test
    void applyClampsAndFallsBack() {
        PageSizePolicy.apply("0");
        assertEquals(1, PageSizePolicy.max());
        PageSizePolicy.apply("100000");
        assertEquals(PageSizePolicy.CEILING, PageSizePolicy.max());
        PageSizePolicy.apply("abc");
        assertEquals(PageSizePolicy.DEFAULT_MAX, PageSizePolicy.max());
        PageSizePolicy.apply(null);
        assertEquals(PageSizePolicy.DEFAULT_MAX, PageSizePolicy.max());
        PageSizePolicy.apply("  ");
        assertEquals(PageSizePolicy.DEFAULT_MAX, PageSizePolicy.max());
    }

    @Test
    void pageQueryValidatesAgainstConfiguredMax() {
        PageSizePolicy.apply("300");
        PageQuery query = new PageQuery();
        query.setSize(300);
        assertDoesNotThrow(query::validate);

        query.setSize(301);
        ParamValidateException ex = assertThrows(ParamValidateException.class, query::validate);
        assertTrue(ex.getMessage().contains("1~300"), ex.getMessage());
    }

    @Test
    void pageQueryDefaultsToTenPerPage() {
        PageQuery query = new PageQuery();
        assertEquals(10, query.size());
        assertEquals(1, query.page());
        query.setSize(0);
        assertEquals(10, query.size());
    }
}
