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
