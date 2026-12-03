package com.dsh.manager.service.compat;

import com.dsh.manager.domain.dto.CompatCheckRequest;
import com.dsh.manager.domain.vo.CompatCheckVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link CompatService} 的判定口径（配置期预检）。 */
class CompatServiceTest {

    private final CompatService service = new CompatService();

    private CompatCheckRequest.Item item(String name, String range) {
        CompatCheckRequest.Item it = new CompatCheckRequest.Item();
        it.setName(name);
        it.setCapType("PLUGIN");
        it.setDshVersionRange(range);
        return it;
    }

    @Test
    void conflictingRangeIsReportedWithBothSides() {
        CompatCheckRequest req = new CompatCheckRequest();
        req.setDshVersionRange(">=0.2.2-rc.5 <0.3.0");
        req.setItems(List.of(item("dsh-base@0.2.0-rc.2", ">=0.2.0-rc.2 <0.2.1")));

        CompatCheckVO vo = service.check(req);

        assertFalse(vo.getCompatible());
        assertEquals(1, vo.getConflicts().size());
        CompatCheckVO.Conflict conflict = vo.getConflicts().get(0);
        assertEquals(">=0.2.0-rc.2 <0.2.1", conflict.getItemRange());
        assertEquals(">=0.2.2-rc.5 <0.3.0", conflict.getTargetRange());
        assertNull(conflict.getOverlap());
        assertEquals(">=0.2.2-rc.5 <0.3.0", vo.getEffectiveRange());
    }

    @Test
    void overlappingRangePasses() {
        CompatCheckRequest req = new CompatCheckRequest();
        req.setDshVersionRange(">=0.2.2-rc.4 <0.3.0");
        req.setItems(List.of(item("@deepseek-ai/dsh-base@0.2.2-rc.5", ">=0.2.2-rc.5")));

        CompatCheckVO vo = service.check(req);

        assertTrue(vo.getCompatible());
        assertTrue(vo.getConflicts().isEmpty());
    }

    @Test
    void anyItemOrAnyTargetDoesNotRaiseConflictButLeavesNotice() {
        CompatCheckRequest wildcardItem = new CompatCheckRequest();
        wildcardItem.setDshVersionRange(">=0.2.2-rc.5");
        wildcardItem.setItems(List.of(item("任意版本插件", "*")));
        CompatCheckVO vo1 = service.check(wildcardItem);
        assertTrue(vo1.getCompatible());
        assertTrue(vo1.getNotices().contains("任意版本插件 未声明 dsh 版本区间"));

        CompatCheckRequest wildcardTarget = new CompatCheckRequest();
        wildcardTarget.setDshVersionRange("*");
        wildcardTarget.setItems(List.of(item("旧版本插件", ">=0.2.0-rc.2 <0.2.1")));
        CompatCheckVO vo2 = service.check(wildcardTarget);
        assertTrue(vo2.getCompatible(), "目标未声明版本时不做冲突判定，避免全量误报");
        assertEquals("*", vo2.getEffectiveRange());
    }

    @Test
    void runtimeVersionIsCheckedAgainstTargetRange() {
        CompatCheckRequest req = new CompatCheckRequest();
        req.setDshVersionRange(">=0.2.0-rc.2 <0.2.1");
        req.setDshVersion("0.2.2-rc.5");

        CompatCheckVO vo = service.check(req);

        assertFalse(vo.getRuntimeAccepted());
        assertTrue(vo.getCompatible(), "客户端版本不匹配只回显 runtimeAccepted，不并入冲突清单");
        assertEquals(1, vo.getNotices().size());
    }

    @Test
    void runtimeVersionAcceptedWhenInsideRange() {
        CompatCheckRequest req = new CompatCheckRequest();
        req.setDshVersionRange(">=0.2.2-rc.4 <0.3.0");
        req.setDshVersion("0.2.2-rc.5");

        CompatCheckVO vo = service.check(req);

        assertTrue(vo.getRuntimeAccepted());
        assertTrue(vo.getNotices().isEmpty());
    }
}
