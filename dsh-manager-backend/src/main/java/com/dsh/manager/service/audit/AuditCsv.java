package com.dsh.manager.service.audit;

import com.dsh.manager.domain.vo.AuditLogVO;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 审计导出 CSV 的渲染器。
 *
 * <p>抽出来的原因：导出有两条入口（按筛选导全部、勾选导部分），两条必须出同一张表头、
 * 同一套转义，否则「留证用的两个文件对不上」。原先这段拼装写在控制器里，既不好测，
 * 也容易被下一次改动改歪一条路径。
 *
 * <p>文件带 UTF-8 BOM：Excel 双击打开不乱码（Windows 版 Excel 对无 BOM 的 UTF-8
 * 会按本地编码解，中文全变问号）。
 */
public final class AuditCsv {

    /** 表头固定顺序：与列顺序一致，下游按位置解析。 */
    public static final String HEADER =
            "时间,模块,动作,目标,操作人,来源,方法,路径,结果,耗时(ms),HTTP状态,失败原因";

    private AuditCsv() {
    }

    /** 渲染正文（不含 BOM）；字段按 RFC 4180 转义。 */
    public static String render(List<AuditLogVO> rows) {
        StringBuilder sb = new StringBuilder(HEADER).append('\n');
        if (rows == null) {
            return sb.toString();
        }
        for (AuditLogVO row : rows) {
            sb.append(cell(row.getCreateTime() == null ? "" : row.getCreateTime().toString())).append(',')
              .append(cell(row.getModuleLabel())).append(',')
              .append(cell(row.getActionLabel())).append(',')
              .append(cell(row.getTargetHint())).append(',')
              .append(cell(row.getOperatorName())).append(',')
              .append(cell(row.getActorType())).append(',')
              .append(cell(row.getRequestMethod())).append(',')
              .append(cell(row.getRequestUri())).append(',')
              .append(cell(row.getResult())).append(',')
              .append(row.getDurationMs() == null ? "" : row.getDurationMs()).append(',')
              .append(row.getHttpStatus() == null ? "" : row.getHttpStatus()).append(',')
              .append(cell(row.getErrorMessage())).append('\n');
        }
        return sb.toString();
    }

    /** 渲染成可直接写进响应的字节：UTF-8 BOM + 正文。 */
    public static byte[] toBytes(List<AuditLogVO> rows) {
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] body = render(rows).getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[bom.length + body.length];
        System.arraycopy(bom, 0, out, 0, bom.length);
        System.arraycopy(body, 0, out, bom.length, body.length);
        return out;
    }

    /** CSV 字段转义：含逗号/引号/换行时加引号，内部引号翻倍。 */
    static String cell(String value) {
        if (value == null) {
            return "";
        }
        boolean needQuote = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0;
        String escaped = value.replace("\"", "\"\"");
        return needQuote ? "\"" + escaped + "\"" : escaped;
    }
}
