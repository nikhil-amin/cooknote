package com.nikhilamin.cooknote.photo;

import com.luciad.imageio.webp.WebPImageReaderSpi;
import com.luciad.imageio.webp.WebPImageWriterSpi;
import com.luciad.imageio.webp.WebPWriteParam;
import com.nikhilamin.cooknote.photo.ImageHeaders.Format;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoInvalidImageException;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoProcessingBusyException;
import com.nikhilamin.cooknote.photo.PhotoValidator.CheckedPhoto;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Iterator;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.stereotype.Component;

/**
 * Turns a checked upload into the two stored versions (research R3 step 6, R4, R5, R14): a strict
 * decode, the EXIF orientation applied, step-wise downscaling to at most 1600 px (display) and
 * 400 px (thumbnail), and lossy WebP encoding from pixels only, so no metadata survives (FR-009).
 * At most {@link #MAX_CONCURRENT_JOBS} photos are worked on at once; others wait their turn.
 */
@Component
class PhotoProcessor {

    static final int DISPLAY_MAX_SIDE = 1600;
    static final int THUMBNAIL_MAX_SIDE = 400;
    static final float DISPLAY_QUALITY = 0.80f;
    static final float THUMBNAIL_QUALITY = 0.75f;

    /** Decoding needs up to about 160 MB; two at once fit a default local heap (research R14). */
    static final int MAX_CONCURRENT_JOBS = 2;

    /** How long a job waits for a free permit before {@code PHOTO_PROCESSING_BUSY} (research R14). */
    static final Duration MAX_WAIT = Duration.ofSeconds(30);

    private final Semaphore permits = new Semaphore(MAX_CONCURRENT_JOBS, true);
    private final Duration maxWait;

    PhotoProcessor() {
        this(MAX_WAIT);
    }

    /** With a shorter wait, for tests. */
    PhotoProcessor(Duration maxWait) {
        this.maxWait = maxWait;
    }

    ProcessedPhoto process(byte[] bytes, CheckedPhoto checked) {
        return withPermit(() -> {
            BufferedImage upright = orient(decode(bytes, checked), checked.orientation());
            BufferedImage display = downscale(upright, DISPLAY_MAX_SIDE);
            BufferedImage thumbnail = downscale(display, THUMBNAIL_MAX_SIDE);
            return new ProcessedPhoto(
                    encode(display, DISPLAY_QUALITY),
                    encode(thumbnail, THUMBNAIL_QUALITY),
                    display.getWidth(),
                    display.getHeight());
        });
    }

    /**
     * Runs the job once one of the permits is free (research R14). A request never waits longer
     * than {@link #MAX_WAIT}, so a burst of uploads cannot hold server threads indefinitely.
     */
    <T> T withPermit(Supplier<T> job) {
        try {
            if (!permits.tryAcquire(maxWait.toNanos(), TimeUnit.NANOSECONDS)) {
                throw new PhotoProcessingBusyException();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting to process a photo", ex);
        }
        try {
            return job.get();
        } finally {
            permits.release();
        }
    }

    // --- Decoding -------------------------------------------------------------------------------------

    /**
     * Decodes the whole image. A reader warning (for example a truncated JPEG, which the JDK would
     * otherwise fill with grey) or any failure is {@code PHOTO_INVALID_IMAGE} (research R3). Large
     * JPEG and PNG files are subsampled while reading, to no less than twice the display size (R5).
     */
    private static BufferedImage decode(byte[] bytes, CheckedPhoto checked) {
        ImageReader reader = reader(checked.format());
        AtomicBoolean warned = new AtomicBoolean();
        reader.addIIOReadWarningListener((source, warning) -> warned.set(true));
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(input, true, true);
            ImageReadParam param = reader.getDefaultReadParam();
            int factor = Math.max(checked.width(), checked.height()) / (2 * DISPLAY_MAX_SIDE);
            if (factor > 1 && checked.format() != Format.WEBP) {
                param.setSourceSubsampling(factor, factor, 0, 0);
            }
            BufferedImage image = reader.read(0, param);
            if (warned.get() || image == null) {
                throw new PhotoInvalidImageException();
            }
            return toRgb(image);
        } catch (IOException | RuntimeException ex) {
            if (ex instanceof PhotoInvalidImageException invalid) {
                throw invalid;
            }
            throw new PhotoInvalidImageException();
        } finally {
            reader.dispose();
        }
    }

    private static ImageReader reader(Format format) {
        if (format == Format.WEBP) {
            // Created directly: the plugin registry depends on the class loader that first used ImageIO.
            try {
                return new WebPImageReaderSpi().createReaderInstance();
            } catch (IOException ex) {
                throw new UncheckedIOException("No WebP reader", ex);
            }
        }
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format == Format.JPEG ? "jpeg" : "png");
        if (!readers.hasNext()) {
            throw new IllegalStateException("The JDK has no " + format + " reader");
        }
        return readers.next();
    }

    /** 8-bit RGB, with alpha only when the image has it; colour profiles are ignored (research R4). */
    private static BufferedImage toRgb(BufferedImage image) {
        boolean alpha = image.getColorModel().hasAlpha();
        int type = alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        if (image.getType() == type) {
            return image;
        }
        BufferedImage converted = new BufferedImage(image.getWidth(), image.getHeight(), type);
        Graphics2D graphics = converted.createGraphics();
        try {
            graphics.drawImage(image, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return converted;
    }

    // --- Orientation (research R4) -------------------------------------------------------------------

    /**
     * Applies an EXIF orientation: 2 mirror, 3 rotate 180°, 4 flip, 5 transpose, 6 rotate 90°
     * clockwise, 7 transverse, 8 rotate 90° anticlockwise. 1 and anything else leave it as it is.
     */
    static BufferedImage orient(BufferedImage source, int orientation) {
        if (orientation < 2 || orientation > 8) {
            return source;
        }
        int w = source.getWidth();
        int h = source.getHeight();
        boolean swap = orientation >= 5;
        int outW = swap ? h : w;
        int outH = swap ? w : h;
        int[] in = source.getRGB(0, 0, w, h, null, 0, w);
        int[] out = new int[in.length];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int dx;
                int dy;
                switch (orientation) {
                    case 2 -> {
                        dx = w - 1 - x;
                        dy = y;
                    }
                    case 3 -> {
                        dx = w - 1 - x;
                        dy = h - 1 - y;
                    }
                    case 4 -> {
                        dx = x;
                        dy = h - 1 - y;
                    }
                    case 5 -> {
                        dx = y;
                        dy = x;
                    }
                    case 6 -> {
                        dx = h - 1 - y;
                        dy = x;
                    }
                    case 7 -> {
                        dx = h - 1 - y;
                        dy = w - 1 - x;
                    }
                    default -> { // 8
                        dx = y;
                        dy = w - 1 - x;
                    }
                }
                out[dy * outW + dx] = in[y * w + x];
            }
        }
        BufferedImage result = new BufferedImage(outW, outH, source.getType());
        result.setRGB(0, 0, outW, outH, out, 0, outW);
        return result;
    }

    // --- Resizing (research R5) ----------------------------------------------------------------------

    /**
     * Scales so the longest side is at most {@code maxSide}, never enlarging: halves step by step
     * with bilinear interpolation, then one bicubic step to the exact size.
     */
    static BufferedImage downscale(BufferedImage image, int maxSide) {
        int longest = Math.max(image.getWidth(), image.getHeight());
        if (longest <= maxSide) {
            return image;
        }
        double scale = (double) maxSide / longest;
        int targetW = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int targetH = Math.max(1, (int) Math.round(image.getHeight() * scale));
        BufferedImage current = image;
        while (current.getWidth() / 2 >= targetW && current.getHeight() / 2 >= targetH) {
            current = resize(
                    current,
                    current.getWidth() / 2,
                    current.getHeight() / 2,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        }
        if (current.getWidth() != targetW || current.getHeight() != targetH) {
            current = resize(current, targetW, targetH, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        }
        return current;
    }

    private static BufferedImage resize(BufferedImage image, int width, int height, Object interpolation) {
        BufferedImage resized = new BufferedImage(width, height, image.getType());
        Graphics2D graphics = resized.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(image, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return resized;
    }

    // --- Encoding (research R5) ----------------------------------------------------------------------

    /** Lossy WebP from pixels only. */
    static byte[] encode(BufferedImage image, float quality) {
        ImageWriter writer;
        try {
            writer = new WebPImageWriterSpi().createWriterInstance();
        } catch (IOException ex) {
            throw new UncheckedIOException("No WebP writer", ex);
        }
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionType(param.getCompressionTypes()[WebPWriteParam.LOSSY_COMPRESSION]);
        param.setCompressionQuality(quality);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException ex) {
            throw new UncheckedIOException("WebP encoding failed", ex);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
