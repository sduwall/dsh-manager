package com.dsh.manager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 【附件下载响应头】端到端集成测试：真实 Tomcat + 真实 HTTP。
 *
 * <p>为什么必须用 RANDOM_PORT 而不是 MockMvc：MockMvc 不经过 Tomcat 的响应头
 * 编码环节，无法复现线上问题。线上现象是「点开反馈详情必刷一串 WARN 堆栈」：
 *
 * <pre>
 * The HTTP response header [Content-Disposition] with value [inline; filename="屏幕截图 ...png"]
 * has been removed from the response because it is invalid
 * java.lang.IllegalArgumentException: The Unicode character [屏] at code point [23,631]
 *     cannot be encoded as it is outside the permitted range of 0 to 255
 * </pre>
 *
 * <p>根因：HTTP 响应头按 ISO-8859-1 编码，中文文件名超出可编码范围，
 * Tomcat 抛异常并丢弃整个 Content-Disposition 头。修复走 RFC 5987 编码，
 * 头值必须是纯 ASCII。
 *
 * <p>本类不走 {@code @Transactional}：真实 HTTP 请求在另一个线程，
 * 测试事务不可见，因此数据由用例自行创建与清理。
 *
 * <p>运行：{@code mvn -Pit test}
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("it")
class FeedbackAttachmentHeaderIT {

    /** 触发本次故障的原始文件名（中文 + 空格）。 */
    private static final String CHINESE_FILE_NAME = "屏幕截图 2026-04-11 215026.png";

    /**
     * 真实截图的字节量（与线上那条附件一致）。
     *
     * <p>用真实大小而非几个字节：线上异常发生在
     * {@code AccessLogFilter.copyBodyToResponse()} —— 即响应体被缓存后回写、
     * Tomcat 真正写头的时刻，只有走完整回写路径才会暴露出来。
     */
    private static final int REAL_PNG_SIZE = 53118;

    /** PNG 文件头，用于校验取回的是完整合法图片。 */
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void 中文附件名_真实Tomcat下响应头正常返回() throws Exception {
        String relative = "it-header-it/" + CHINESE_FILE_NAME;
        Path file = Path.of("data", "feedback-attachments", relative);
        Files.createDirectories(file.getParent());
        Files.write(file, fakePng(REAL_PNG_SIZE));
        Long attachmentId = null;
        try {
            jdbc.update("INSERT INTO tbl_feedback_attachment "
                            + "(feedback_id, user_id, file_name, storage_path, content_type, file_size, create_time) "
                            + "VALUES (?, ?, ?, ?, ?, ?, NOW())",
                    1L, "it-admin-sub", CHINESE_FILE_NAME, relative, "image/png", (long) REAL_PNG_SIZE);
            attachmentId = jdbc.queryForObject(
                    "SELECT id FROM tbl_feedback_attachment WHERE storage_path = ?",
                    Long.class, relative);

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(ItOidcTestSupport.IT_ADMIN_TOKEN);
            ResponseEntity<byte[]> resp = rest.exchange(
                    "/api/v1/client/feedback/attachment/" + attachmentId,
                    HttpMethod.GET, new HttpEntity<>(headers), byte[].class);

            assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);

            String disposition = resp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
            assertThat(disposition)
                    .as("Content-Disposition 不能被 Tomcat 丢弃（旧写法会因中文名被移除）")
                    .isNotNull();
            assertThat(disposition)
                    .as("响应头值必须能被 ISO-8859-1 编码，否则 Tomcat 写头时抛 IllegalArgumentException")
                    .matches("^[\\x00-\\x7F]*$");
            assertThat(disposition)
                    .as("应按 RFC 5987 给出 UTF-8 原始文件名")
                    .contains("filename*=UTF-8''");

            // 响应体必须完整回写：前端靠它渲染 <img>，缺一字节就是「图片加载失败」
            byte[] body = resp.getBody();
            assertThat(body).isNotNull();
            assertThat(body.length).isEqualTo(REAL_PNG_SIZE);
            assertThat(body).startsWith(PNG_MAGIC);
        } finally {
            if (attachmentId != null) {
                jdbc.update("DELETE FROM tbl_feedback_attachment WHERE id = ?", attachmentId);
            }
            Files.deleteIfExists(file);
        }
    }

    /** 造一个带合法 PNG 文件头、指定长度的字节数组。 */
    private byte[] fakePng(int size) {
        byte[] bytes = new byte[size];
        System.arraycopy(PNG_MAGIC, 0, bytes, 0, PNG_MAGIC.length);
        for (int i = PNG_MAGIC.length; i < size; i++) {
            bytes[i] = (byte) (i % 251);
        }
        return bytes;
    }
}
