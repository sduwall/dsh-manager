package com.dsh.manager.service.workspace;

import com.dsh.manager.exception.BizException;
import com.dsh.manager.exception.ErrorCode;
import com.dsh.manager.exception.ParamValidateException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Set;

/**
 * 工作台图标归一化：上传任意图片，统一产出 64x64 PNG 的 base64。
 *
 * <p>固定尺寸在服务端兑现而非只靠前端 CSS：避免超大原图随工作台列表下发，
 * 也保证所有工作台在不同客户端显示一致。裁剪策略为中心正方形裁剪后缩放。
 */
@Slf4j
@Service
public class WorkspaceIconService {

    /** 统一输出边长。 */
    public static final int ICON_SIZE = 64;
    /** 原图上限 2MB，防止单请求打满内存。 */
    private static final long MAX_UPLOAD_BYTES = 2L * 1024 * 1024;
    /** base64 上限 32KB，64x64 PNG 正常远小于此值。 */
    private static final int MAX_ENCODED_BYTES = 32 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of(
            "image/png", "image/jpeg", "image/gif", "image/webp", "image/bmp");

    /** @return 64x64 PNG 的 base64（不含 data URL 前缀）。 */
    public String normalize(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ParamValidateException("图标文件为空");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new ParamValidateException("图标不能超过 2MB");
        }
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (!ALLOWED_TYPES.contains(contentType)) {
            throw new ParamValidateException("仅支持 PNG / JPEG / GIF / WEBP / BMP 图片");
        }

        BufferedImage source;
        try {
            source = ImageIO.read(file.getInputStream());
        } catch (IOException e) {
            throw new ParamValidateException("读取图标失败：" + e.getMessage());
        }
        if (source == null || source.getWidth() <= 0 || source.getHeight() <= 0) {
            throw new ParamValidateException("无法解析图片内容");
        }

        BufferedImage icon = new BufferedImage(ICON_SIZE, ICON_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = icon.createGraphics();
        try {
            // 先清空为全透明，避免非正方形原图缩放后角落残留黑底。
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0, 0, ICON_SIZE, ICON_SIZE);
            g.setComposite(AlphaComposite.SrcOver);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int side = Math.min(source.getWidth(), source.getHeight());
            int x = (source.getWidth() - side) / 2;
            int y = (source.getHeight() - side) / 2;
            g.drawImage(source, 0, 0, ICON_SIZE, ICON_SIZE, x, y, x + side, y + side, null);
        } finally {
            g.dispose();
        }

        byte[] png;
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (!ImageIO.write(icon, "png", out)) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "PNG 编码器不可用");
            }
            png = out.toByteArray();
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "生成图标失败：" + e.getMessage());
        }
        String base64 = Base64.getEncoder().encodeToString(png);
        if (base64.length() > MAX_ENCODED_BYTES) {
            throw new ParamValidateException("图标编码后过大，请换一张更简单的图片");
        }
        return base64;
    }
}
