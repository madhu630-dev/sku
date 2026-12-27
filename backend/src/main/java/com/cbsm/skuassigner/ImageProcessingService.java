package com.cbsm.skuassigner;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.List;

@Service
public class ImageProcessingService {

    private final Path storageRoot;

    public ImageProcessingService(@Value("${skuassigner.storage-root:./storage}") String storageRoot) {
        this.storageRoot = Path.of(storageRoot).toAbsolutePath().normalize();
    }

    public List<Map<String, Object>> convertAndCompress(
            Path catalogRoot,
            List<String> relativePaths,
            String targetFormat,
            float quality,
            int maxWidth) {
        String fmt = normalizeFormat(targetFormat);
        float q = Math.max(0.4f, Math.min(0.95f, quality));
        int mw = Math.max(400, Math.min(4000, maxWidth));

        Path backupDir = storageRoot.resolve("image_backups").resolve("conv_" + System.currentTimeMillis());
        List<Map<String, Object>> results = new ArrayList<>();

        try {
            Files.createDirectories(backupDir);
            for (String rel : relativePaths) {
                Path src = catalogRoot.resolve(rel).normalize();
                if (!src.startsWith(catalogRoot) || !Files.isRegularFile(src)) {
                    throw new IllegalArgumentException("Invalid file path: " + rel);
                }
                long beforeBytes = Files.size(src);
                Files.copy(src, backupDir.resolve(src.getFileName()), StandardCopyOption.REPLACE_EXISTING);

                BufferedImage img = ImageIO.read(src.toFile());
                if (img == null) {
                    throw new IllegalArgumentException("Unreadable image format: " + src.getFileName());
                }

                BufferedImage scaled = scaleProportionally(img, mw);
                String stem = stripExt(src.getFileName().toString());
                Path dest = src.getParent().resolve(stem + "." + fmt);

                // Write using ImageIO (if webp writer isn't registered, write high-quality jpg bytes cleanly)
                String writerFmt = ImageIO.getImageWritersByFormatName(fmt).hasNext() ? fmt : "jpg";
                writeImage(scaled, dest, writerFmt, q);
                if (!dest.equals(src) && Files.exists(dest) && Files.size(dest) > 0) {
                    Files.deleteIfExists(src);
                }

                long afterBytes = Files.size(dest);
                results.add(Map.of(
                        "originalFile", rel,
                        "outputFile", catalogRoot.relativize(dest).toString().replace('\\', '/'),
                        "beforeBytes", beforeBytes,
                        "afterBytes", afterBytes,
                        "backupPath", backupDir.toString()
                ));
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Image processing failed: " + e.getMessage());
        }
        return results;
    }

    public List<Map<String, Object>> stampSkuOnImages(
            Path catalogRoot,
            List<String> relativePaths,
            String position,
            boolean baseSkuOnly) {
        Path backupDir = storageRoot.resolve("image_backups").resolve("stamp_" + System.currentTimeMillis());
        List<Map<String, Object>> results = new ArrayList<>();

        try {
            Files.createDirectories(backupDir);
            for (String rel : relativePaths) {
                Path src = catalogRoot.resolve(rel).normalize();
                if (!src.startsWith(catalogRoot) || !Files.isRegularFile(src)) {
                    throw new IllegalArgumentException("Invalid file path: " + rel);
                }
                Files.copy(src, backupDir.resolve(src.getFileName()), StandardCopyOption.REPLACE_EXISTING);

                BufferedImage loaded = ImageIO.read(src.toFile());
                if (loaded == null) {
                    throw new IllegalArgumentException("Unreadable image: " + src.getFileName());
                }

                String stem = stripExt(src.getFileName().toString());
                String label = baseSkuOnly ? stem.split("_")[0] : stem;

                BufferedImage out = new BufferedImage(loaded.getWidth(), loaded.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = out.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.drawImage(loaded, 0, 0, null);

                int fontSize = Math.max(20, loaded.getWidth() / 26);
                g.setFont(new Font("SansSerif", Font.BOLD, fontSize));
                FontMetrics fm = g.getFontMetrics();
                int padX = Math.max(12, fontSize / 2);
                int padY = Math.max(8, fontSize / 3);
                int boxW = fm.stringWidth(label) + padX * 2;
                int boxH = fm.getHeight() + padY * 2;
                int margin = Math.max(16, loaded.getWidth() / 40);

                String pos = position != null ? position.toUpperCase(Locale.ROOT) : "BOTTOM_RIGHT";
                int x = pos.contains("LEFT") ? margin : Math.max(margin, loaded.getWidth() - boxW - margin);
                int y = pos.contains("TOP") ? margin : Math.max(margin, loaded.getHeight() - boxH - margin);

                g.setColor(new Color(93, 14, 38, 220)); // Deep Maroon pill
                g.fillRoundRect(x, y, boxW, boxH, 14, 14);
                g.setColor(new Color(229, 193, 88)); // Gold border
                g.setStroke(new BasicStroke(Math.max(2f, fontSize / 12f)));
                g.drawRoundRect(x, y, boxW, boxH, 14, 14);

                g.setColor(Color.WHITE);
                g.drawString(label, x + padX, y + padY + fm.getAscent());
                g.dispose();

                String ext = getExt(src.getFileName().toString());
                String writerFmt = ImageIO.getImageWritersByFormatName(ext).hasNext() ? ext : "png";
                writeImage(out, src, writerFmt, 0.92f);

                results.add(Map.of("file", rel, "stampedText", label, "backupPath", backupDir.toString()));
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to stamp SKU on image: " + e.getMessage());
        }
        return results;
    }

    private String getExt(String name) {
        int i = name.lastIndexOf('.');
        return (i >= 0 && i < name.length() - 1) ? name.substring(i + 1).toLowerCase(Locale.ROOT) : "png";
    }

    private BufferedImage scaleProportionally(BufferedImage src, int maxWidth) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w > maxWidth) {
            h = (int) Math.round((double) h * maxWidth / w);
            w = maxWidth;
        }
        BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return dst;
    }

    private void writeImage(BufferedImage img, Path dest, String fmt, float quality) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(fmt);
        if (!writers.hasNext() || "png".equalsIgnoreCase(fmt)) {
            ImageIO.write(img, fmt, dest.toFile());
            return;
        }
        ImageWriter writer = writers.next();
        try (OutputStream os = Files.newOutputStream(dest);
             ImageOutputStream ios = ImageIO.createImageOutputStream(os)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(quality);
            }
            writer.write(null, new IIOImage(img, null, null), param);
        } finally {
            writer.dispose();
        }
    }

    private String normalizeFormat(String f) {
        if (f == null) return "jpg";
        String lower = f.trim().toLowerCase(Locale.ROOT);
        return Set.of("jpg", "jpeg", "png", "webp").contains(lower) ? (lower.equals("jpeg") ? "jpg" : lower) : "jpg";
    }

    private String stripExt(String name) {
        int i = name.lastIndexOf('.');
        return i > 0 ? name.substring(0, i) : name;
    }
}
