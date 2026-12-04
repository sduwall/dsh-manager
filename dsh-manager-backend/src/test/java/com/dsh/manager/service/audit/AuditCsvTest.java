package com.dsh.manager.service.audit;

import com.dsh.manager.domain.vo.AuditLogVO;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 审计导出 CSV 渲染：表头、转义、BOM、行顺序。
 *
 * <p>两条导出入口（筛选导全部 / 勾选导部分）共用这里，所以这些断言同时也是
 * 「两个入口导出的表头必须一致」的回归保护。
 */
class AuditCsvTest {

    private static AuditLogVO row(Long id, String target, String error) {
        AuditLogVO vo = new AuditLogVO();
        vo.setId(id);
        vo.setCreateTime(LocalDateTime.of(2026, 12, 4, 10, 30, 0));
        vo.setModule("plugin");
        vo.setModuleLabel("插件");
        vo.setAction("UPDATE");
        vo.setActionLabel("更新");
        vo.setTargetHint(target);
        vo.setOperatorName("wall");
        vo.setActorType("ADMIN");
        vo.setRequestMethod("PUT");
        vo.setRequestUri("/api/v1/plugin/1");
        vo.setResult(error == null ? "SUCCESS" : "FAIL");
        vo.setDurationMs(12L);
        vo.setHttpStatus(200);
        vo.setErrorMessage(error);
        return vo;
    }

    @Test
    void rendersHeaderOnlyWhenNoRows() {
        String csv = AuditCsv.render(List.of());
        assertEquals(AuditCsv.HEADER + "\n", csv);
        assertTrue(csv.startsWith("时间,模块,动作"));
    }

    @Test
    void escapesCommaQuoteAndNewline() {
        String csv = AuditCsv.render(List.of(row(1L, "a,b", "第一行\n第二行 \"引号\"")));
        // 含逗号 → 整字段加引号
        assertTrue(csv.contains("\"a,b\""), csv);
        // 含换行与引号 → 加引号且内部引号翻倍
        assertTrue(csv.contains("\"第一行\n第二行 \"\"引号\"\"\""), csv);
    }

    @Test
    void keepsNumberFieldsEmptyWhenNull() {
        AuditLogVO vo = row(2L, "ok", null);
        vo.setDurationMs(null);
        vo.setHttpStatus(null);
        String csv = AuditCsv.render(List.of(vo));
        assertTrue(csv.contains("SUCCESS,,,"), "空数值字段应输出为空单元格而不是 null：" + csv);
    }

    @Test
    void writesBomForExcel() {
        byte[] bytes = AuditCsv.toBytes(List.of(row(3L, "x", null)));
        assertEquals((byte) 0xEF, bytes[0]);
        assertEquals((byte) 0xBB, bytes[1]);
        assertEquals((byte) 0xBF, bytes[2]);
        String text = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        assertTrue(text.startsWith(AuditCsv.HEADER));
    }

    @Test
    void keepsInputOrder() {
        String csv = AuditCsv.render(List.of(row(9L, "second", null), row(4L, "first", null)));
        assertTrue(csv.indexOf("second") < csv.indexOf("first"), "渲染不应重排行顺序");
    }
}
