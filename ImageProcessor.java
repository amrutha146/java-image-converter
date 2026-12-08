import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Performs image decoding, conversion, compression, and resizing on the server. */
public final class ImageProcessor {
    // Guard against images that would use excessive memory when decoded.
    private static final long MAX_PIXELS = 40_000_000L;

    private ImageProcessor() {}

    /**
     * Convert: re-encode data into a (possibly different) format.
     * quality (0-100) is used for JPG compression.
     */
    public static byte[] convert(byte[] data, String format, int quality) throws IOException {
        // Decode once, then encode the same pixels in the requested output format.
        BufferedImage img = readImage(data);
        return encode(img, format, quality, qualityToPngLevel(quality));
    }

    /**
     * Compress: reduce file size while keeping the same format.
     * quality 0-100:
     *   JPG  -> JPEG quality factor (100 = best quality / least compression)
     *   PNG  -> Deflate compression mapped from quality (0 = max compression, 100 = no compression)
     *   BMP  -> proportional rescale (quality 50 = half resolution, etc.)
     */
    public static byte[] compress(byte[] data, String format, int quality) throws IOException {
        // Decode the source. BMP has no quality setting, so this implementation
        // reduces its dimensions to make the resulting file smaller.
        BufferedImage img = readImage(data);

        if ("bmp".equals(format)) {
            double scale = Math.max(0.05, Math.min(1.0, quality / 100.0));
            int w = Math.max(1, (int)(img.getWidth()  * scale));
            int h = Math.max(1, (int)(img.getHeight() * scale));
            img = rescale(img, w, h);
        }

        // For PNG, invert quality -> compression level (high quality = low compression = small deflate level)
        int pngLevel = qualityToPngLevel(quality);
        return encode(img, format, quality, pngLevel);
    }

    /**
     * Compress to fit within targetBytes (best quality/resolution that stays <= targetBytes).
     */
    public static byte[] compressToSize(byte[] data, String format, int targetBytes) throws IOException {
        if (targetBytes <= 0) throw new IOException("Target size must be positive");
        BufferedImage img = readImage(data);

        // JPEG supports a quality setting. Search for the highest quality that
        // fits; if that is not enough, reduce dimensions and search again.
        if ("jpg".equals(format)) {
            byte[] best = binarySearchJpg(img, targetBytes);
            if (best != null) return best;

            // Even lowest JPEG quality exceeded targetBytes — downscale dimensions iteratively
            BufferedImage cur = img;
            byte[] smallest = encode(cur, "jpg", 10, 0);
            for (int round = 0; round < 8 && smallest.length > targetBytes; round++) {
                double factor = Math.max(0.2, Math.min(0.85, Math.sqrt((double) targetBytes / smallest.length) * 0.9));
                int w = Math.max(16, (int) (cur.getWidth() * factor));
                int h = Math.max(16, (int) (cur.getHeight() * factor));
                if (w == cur.getWidth() && h == cur.getHeight()) break;
                cur = rescale(cur, w, h);
                byte[] candidate = binarySearchJpg(cur, targetBytes);
                if (candidate != null) return candidate;
                smallest = encode(cur, "jpg", 10, 0);
            }
            if (smallest.length > targetBytes) {
                throw new IOException("Target size cannot be met without reducing the image below 16x16 pixels");
            }
            return smallest;
        }

        // PNG / BMP: encode with strong compression first, then downscale in
        // steps until the encoded result fits or the minimum dimensions are reached.
        BufferedImage cur = img;
        byte[] out = encode(cur, format, 75, 9);
        for (int round = 0; round < 8 && out.length > targetBytes; round++) {
            double factor = Math.max(0.2, Math.min(0.85, Math.sqrt((double) targetBytes / out.length) * 0.9));
            int w = Math.max(16, (int) (cur.getWidth() * factor));
            int h = Math.max(16, (int) (cur.getHeight() * factor));
            if (w == cur.getWidth() && h == cur.getHeight()) break;
            cur = rescale(cur, w, h);
            out = encode(cur, format, 75, 9);
        }
        if (out.length > targetBytes) {
            throw new IOException("Target size cannot be met without reducing the image below 16x16 pixels");
        }
        return out;
    }

    private static byte[] binarySearchJpg(BufferedImage img, int targetBytes) throws IOException {
        // JPEG size generally falls as quality falls, so binary search avoids
        // trying every quality value. Keep the highest quality that fits.
        int lo = 5, hi = 95;
        byte[] best = null;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            byte[] encoded = encode(img, "jpg", mid, 0);
            if (encoded.length <= targetBytes) {
                best = encoded;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return best;
    }

    private static BufferedImage readImage(byte[] data) throws IOException {
        // ImageIO detects the source format from its contents, not the filename.
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
        if (image == null) throw new IOException("Not a valid or supported image");
        long pixels = (long) image.getWidth() * image.getHeight();
        if (pixels > MAX_PIXELS) {
            throw new IOException("Image dimensions exceed the " + MAX_PIXELS + " pixel limit");
        }
        return image;
    }

    // ---- private helpers ------------------------------------------------

    private static int qualityToPngLevel(int quality) {
        // PNG's compression scale runs opposite to the user-facing quality scale.
        // quality 100 -> pngLevel 0 (least compression, fastest)
        // quality 0   -> pngLevel 9 (most compression, smallest file)
        return (int) Math.round((100 - Math.max(0, Math.min(100, quality))) / 100.0 * 9);
    }

    private static byte[] encode(BufferedImage img, String format, int jpgQuality, int pngLevel)
            throws IOException {
        // JPEG and BMP do not preserve transparency. Flatten alpha onto white first.
        if (!"png".equals(format)) img = toRgb(img);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        switch (format) {
            case "jpg": {
                ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
                ImageWriteParam p = writer.getDefaultWriteParam();
                p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                p.setCompressionQuality(Math.max(0, Math.min(100, jpgQuality)) / 100f);
                try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
                    writer.setOutput(ios);
                    writer.write(null, new IIOImage(img, null, null), p);
                } finally {
                    writer.dispose();
                }
                break;
            }
            case "png": {
                ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
                ImageWriteParam p = writer.getDefaultWriteParam();
                if (p.canWriteCompressed()) {
                    p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    p.setCompressionType(p.getCompressionTypes()[0]);
                    // ImageWriteParam compression quality: 1.0=least compressed, 0.0=most compressed
                    p.setCompressionQuality(1.0f - pngLevel / 9.0f);
                }
                try (ImageOutputStream ios = ImageIO.createImageOutputStream(bos)) {
                    writer.setOutput(ios);
                    writer.write(null, new IIOImage(img, null, null), p);
                } finally {
                    writer.dispose();
                }
                break;
            }
            default:
                if (!ImageIO.write(img, format, bos))
                    throw new IOException("No writer for format " + format);
        }
        return bos.toByteArray();
    }

    private static BufferedImage rescale(BufferedImage src, int w, int h) {
        // Bilinear interpolation gives a smoother resized image than nearest-neighbor.
        BufferedImage out = new BufferedImage(w, h,
                src.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    private static BufferedImage toRgb(BufferedImage src) {
        // Composite transparent pixels over white before writing a non-alpha format.
        if (src.getType() == BufferedImage.TYPE_INT_RGB) return src;
        BufferedImage rgb = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return rgb;
    }
}
