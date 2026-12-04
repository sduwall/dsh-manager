package com.dsh.manager.service.client;

import com.dsh.manager.domain.vo.UiPolicyVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 客户端分页策略：通用配置 → 客户端可用的档位清单。
 *
 * <p>这里只测纯函数（不启 Spring），因为真正的价值在「脏配置 / 缺配置时仍给出一套可用档位」。
 */
class UiPolicyServiceTest {

    @Test
    void parsesConfiguredOptions() {
        assertEquals(List.of(10, 20, 50, 100), UiPolicyService.parseOptions("10,20,50,100", 100));
    }

    @Test
    void sortsDedupesAndAcceptsChineseSeparators() {
        assertEquals(List.of(10, 30, 50), UiPolicyService.parseOptions("50, 10，30；10", 100));
    }

    @Test
    void dropsIllegalAndOverMaxItems() {
        assertEquals(List.of(10, 20), UiPolicyService.parseOptions("0,10,abc,20,200", 100));
    }

    @Test
    void maxFallsBackAndClamps() {
        assertEquals(100, UiPolicyService.parseMax(null));
        assertEquals(100, UiPolicyService.parseMax("abc"));
        assertEquals(10, UiPolicyService.parseMax("3"));
        assertEquals(1000, UiPolicyService.parseMax("100000"));
        assertEquals(300, UiPolicyService.parseMax("300"));
    }

    @Test
    void emptyOptionsFallBackToLocalDefaults() {
        UiPolicyVO vo = UiPolicyService.build(List.of(), 100);
        assertEquals(List.of(10, 20, 50), vo.getPageSizeOptions());
        assertEquals(10, vo.getDefaultPageSize());
        assertEquals(100, vo.getMaxPageSize());
    }

    @Test
    void fallbackOptionsThatExceedMaxAreDropped() {
        UiPolicyVO vo = UiPolicyService.build(List.of(), 40);
        assertEquals(List.of(10, 20), vo.getPageSizeOptions());
        assertEquals(10, vo.getDefaultPageSize());
    }

    @Test
    void defaultPageSizePrefersTenElseSmallest() {
        assertEquals(10, UiPolicyService.build(List.of(5, 10, 20), 100).getDefaultPageSize());
        assertEquals(5, UiPolicyService.build(List.of(5, 20), 100).getDefaultPageSize());
    }
}
