package com.dsh.manager.service.workspace;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 工作台图标归一化：任意尺寸输入都产出 64x64 PNG 的 base64。 */
class WorkspaceIconServiceTest {

    private final WorkspaceIconService service = new WorkspaceIconService();

    @Test
    void normalizesAnyImageTo64x64Png() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "wide.png", "image/png", png(320, 120));

        String base64 = service.normalize(file);

        byte[] bytes = Base64.getDecoder().decode(base64);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(bytes));
        assertTrue(decoded != null, "产物应为可解码 PNG");
        assertEquals(WorkspaceIconService.ICON_SIZE, decoded.getWidth());
        assertEquals(WorkspaceIconService.ICON_SIZE, decoded.getHeight());
    }

    @Test
    void rejectsNonImageContent() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "bad.png", "image/png", "not-an-image".getBytes());
        assertThrows(Exception.class, () -> service.normalize(file));
    }

    @Test
    void rejectsUnsupportedMime() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "bad.exe", "application/octet-stream", png(10, 10));
        assertThrows(Exception.class, () -> service.normalize(file));
    }

    @Test
    void defaultIconDrawsFirstGlyphAndIsDeterministic() throws Exception {
        String first = service.defaultIcon("语音复盘工作台");
        String second = service.defaultIcon("语音复盘工作台");

        byte[] bytes = Base64.getDecoder().decode(first);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(bytes));
        assertTrue(decoded != null, "默认图标应为可解码 PNG");
        assertEquals(WorkspaceIconService.ICON_SIZE, decoded.getWidth());
        assertEquals(WorkspaceIconService.ICON_SIZE, decoded.getHeight());
        // 同一名称生成同一张图，客户端可以按内容比对缓存
        assertEquals(first, second);

        // 首字：中文按码点取第一个字
        assertEquals("语", WorkspaceIconService.firstGlyph("语音复盘工作台"));
        assertEquals("?", WorkspaceIconService.firstGlyph("   "));
    }

    @Test
    void defaultIconPaintsBackgroundAndText() throws Exception {
        String base64 = service.defaultIcon("wall-web");
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(base64)));
        // 顶部中点应在圆角内的实心底色上（左上角是圆角外的透明区）
        int background = decoded.getRGB(WorkspaceIconService.ICON_SIZE / 2, 6);
        int alpha = (background >>> 24);
        assertTrue(alpha > 200, "圆角内应是不透明底色");
        // 字心区域与底色不同（画了白色文字）
        int centerX = WorkspaceIconService.ICON_SIZE / 2;
        int centerY = WorkspaceIconService.ICON_SIZE / 2;
        boolean hasTextPixels = false;
        for (int x = centerX - 12; x < centerX + 12 && !hasTextPixels; x++) {
            for (int y = centerY - 12; y < centerY + 12; y++) {
                if (decoded.getRGB(x, y) != background) {
                    hasTextPixels = true;
                    break;
                }
            }
        }
        assertTrue(hasTextPixels, "默认图标上应有首字笔画");
    }

    private byte[] png(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
