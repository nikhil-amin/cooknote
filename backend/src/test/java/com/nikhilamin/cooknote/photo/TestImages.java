package com.nikhilamin.cooknote.photo;

import com.luciad.imageio.webp.WebPImageWriterSpi;
import com.luciad.imageio.webp.WebPWriteParam;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * Image fixtures generated in tests (research R18): plain and noisy JPEG, PNG and WebP images, a
 * camera-sized JPEG, EXIF with orientation, GPS and camera make, and broken or misleading files.
 * The only committed images are the two animated ones under {@code src/test/resources/photo/}.
 */
public final class TestImages {

    /** The camera make written into EXIF; must never appear in logs or served images. */
    public static final String CAMERA_MAKE = "ZephyrCam-Q7X";

    private TestImages() {}

    // --- Plain images -------------------------------------------------------------------------------

    /** A four-colour image: red, green, blue and yellow quadrants (top-left, top-right, …). */
    public static BufferedImage quadrants(int width, int height, boolean alpha) {
        BufferedImage image =
                new BufferedImage(width, height, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(alpha ? new Color(255, 0, 0, 128) : Color.RED);
        g.fillRect(0, 0, width / 2, height / 2);
        g.setColor(Color.GREEN);
        g.fillRect(width / 2, 0, width - width / 2, height / 2);
        g.setColor(Color.BLUE);
        g.fillRect(0, height / 2, width / 2, height - height / 2);
        g.setColor(Color.YELLOW);
        g.fillRect(width / 2, height / 2, width - width / 2, height - height / 2);
        g.dispose();
        return image;
    }

    /** A photo-like image: smooth gradients with per-pixel noise, which compresses like a photo. */
    public static BufferedImage noisy(int width, int height, long seed, int amplitude) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(seed);
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int r = clamp(x * 255 / width + random.nextInt(2 * amplitude + 1) - amplitude);
                int g = clamp(y * 255 / height + random.nextInt(2 * amplitude + 1) - amplitude);
                int b = clamp((x + y) * 255 / (width + height) + random.nextInt(2 * amplitude + 1) - amplitude);
                row[x] = (r << 16) | (g << 8) | b;
            }
            image.setRGB(0, y, width, 1, row, 0, width);
        }
        return image;
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }

    public static byte[] jpeg(int width, int height) {
        return jpeg(quadrants(width, height, false), 0.9f);
    }

    public static byte[] png(int width, int height, boolean alpha) {
        return png(quadrants(width, height, alpha));
    }

    public static byte[] webp(int width, int height) {
        return webp(quadrants(width, height, false));
    }

    public static byte[] jpeg(BufferedImage image, float quality) {
        try {
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
                writer.setOutput(stream);
                writer.write(null, new IIOImage(image, null, null), param);
            } finally {
                writer.dispose();
            }
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static byte[] png(BufferedImage image) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static byte[] webp(BufferedImage image) {
        try {
            ImageWriter writer = new WebPImageWriterSpi().createWriterInstance();
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionType(param.getCompressionTypes()[WebPWriteParam.LOSSY_COMPRESSION]);
            param.setCompressionQuality(0.9f);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
                writer.setOutput(stream);
                writer.write(null, new IIOImage(image, null, null), param);
            } finally {
                writer.dispose();
            }
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /**
     * A phone-camera-like JPEG: 4000 × 3000 with photo-like noise, between 4 and 5 MiB (SC-002). The
     * quality is lowered until it fits.
     */
    public static byte[] cameraJpeg() {
        BufferedImage image = noisy(4000, 3000, 42, 40);
        for (float quality = 0.95f; quality > 0.3f; quality -= 0.05f) {
            byte[] bytes = jpeg(image, quality);
            if (bytes.length <= PhotoValidator.MAX_BYTES) {
                return bytes;
            }
        }
        throw new IllegalStateException("Could not make a camera JPEG under 5 MiB");
    }

    // --- EXIF ---------------------------------------------------------------------------------------

    /**
     * Little-endian TIFF-structured EXIF: IFD0 with orientation, camera make and a GPS IFD pointer,
     * and a GPS IFD with latitude reference and latitude.
     */
    public static byte[] exif(int orientation) {
        byte[] make = (CAMERA_MAKE + "\0").getBytes(StandardCharsets.US_ASCII);
        int ifd0 = 8;
        int ifd0Entries = 3;
        int ifd0Size = 2 + ifd0Entries * 12 + 4;
        int gps = ifd0 + ifd0Size;
        int gpsEntries = 2;
        int gpsSize = 2 + gpsEntries * 12 + 4;
        int makeOffset = gps + gpsSize;
        int latitudeOffset = makeOffset + make.length;
        ByteBuffer b = ByteBuffer.allocate(latitudeOffset + 24).order(ByteOrder.LITTLE_ENDIAN);
        b.put((byte) 'I').put((byte) 'I').putShort((short) 42).putInt(ifd0);
        b.putShort((short) ifd0Entries);
        entry(b, 0x010F, 2, make.length, makeOffset); // Make, ASCII
        b.putShort((short) 0x0112)
                .putShort((short) 3)
                .putInt(1)
                .putShort((short) orientation)
                .putShort((short) 0);
        entry(b, 0x8825, 4, 1, gps); // GPS IFD pointer
        b.putInt(0);
        b.putShort((short) gpsEntries);
        b.putShort((short) 0x0001)
                .putShort((short) 2)
                .putInt(2)
                .put((byte) 'N')
                .put((byte) 0)
                .putShort((short) 0);
        entry(b, 0x0002, 5, 3, latitudeOffset); // GPSLatitude, 3 RATIONAL
        b.putInt(0);
        b.put(make);
        b.putInt(51).putInt(1).putInt(30).putInt(1).putInt(1234).putInt(100);
        return b.array();
    }

    private static void entry(ByteBuffer b, int tag, int type, int count, int value) {
        b.putShort((short) tag).putShort((short) type).putInt(count).putInt(value);
    }

    /** A JPEG of the image with an EXIF APP1 segment after the JFIF one. */
    public static byte[] jpegWithExif(BufferedImage image, int orientation) {
        byte[] jpeg = jpeg(image, 0.92f);
        byte[] exif = exif(orientation);
        byte[] payload = concat("Exif\0\0".getBytes(StandardCharsets.ISO_8859_1), exif);
        int length = payload.length + 2;
        byte[] segment = concat(new byte[] {(byte) 0xFF, (byte) 0xE1, (byte) (length >> 8), (byte) length}, payload);
        int insertAt = 2;
        if ((jpeg[2] & 0xFF) == 0xFF && (jpeg[3] & 0xFF) == 0xE0) {
            insertAt = 4 + (((jpeg[4] & 0xFF) << 8) | (jpeg[5] & 0xFF));
        }
        return concat(Arrays.copyOfRange(jpeg, 0, insertAt), segment, Arrays.copyOfRange(jpeg, insertAt, jpeg.length));
    }

    /** A PNG of the image with an {@code eXIf} chunk before the image data. */
    public static byte[] pngWithExif(BufferedImage image, int orientation) {
        byte[] png = png(image);
        int idat = pngChunkOffset(png, "IDAT");
        return concat(
                Arrays.copyOfRange(png, 0, idat),
                pngChunk("eXIf", exif(orientation)),
                Arrays.copyOfRange(png, idat, png.length));
    }

    /** A WebP of the image in the extended format, with an {@code EXIF} chunk. */
    public static byte[] webpWithExif(BufferedImage image, int orientation) {
        List<byte[]> chunks = new ArrayList<>(riffChunks(webp(image)));
        String first = new String(chunks.getFirst(), 0, 4, StandardCharsets.ISO_8859_1);
        if (first.equals("VP8X")) {
            chunks.getFirst()[8] |= 0x08;
        } else {
            chunks.addFirst(vp8x(0x08, image.getWidth(), image.getHeight()));
        }
        chunks.add(riffChunk("EXIF", exif(orientation)));
        return riff(chunks);
    }

    // --- Broken and misleading files ----------------------------------------------------------------

    /** A noisy JPEG cut off in the middle of its image data. */
    public static byte[] truncatedJpeg() {
        byte[] whole = jpeg(noisy(400, 300, 7, 30), 0.9f);
        return Arrays.copyOf(whole, whole.length * 6 / 10);
    }

    /** A PNG whose header claims 20,000 × 20,000 pixels, with a little image data. */
    public static byte[] pngClaiming(int width, int height) {
        ByteBuffer ihdr = ByteBuffer.allocate(13).putInt(width).putInt(height);
        ihdr.put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
        Deflater deflater = new Deflater();
        deflater.setInput(new byte[64]);
        deflater.finish();
        byte[] compressed = new byte[128];
        int length = deflater.deflate(compressed);
        return concat(
                new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'},
                pngChunk("IHDR", ihdr.array()),
                pngChunk("IDAT", Arrays.copyOf(compressed, length)),
                pngChunk("IEND", new byte[0]));
    }

    /** A WebP whose extended header claims the given canvas, followed by a small real frame. */
    public static byte[] webpClaiming(int width, int height) {
        List<byte[]> chunks = new ArrayList<>(riffChunks(webp(8, 8)));
        chunks.removeIf(chunk -> new String(chunk, 0, 4, StandardCharsets.ISO_8859_1).equals("VP8X"));
        chunks.addFirst(vp8x(0, width, height));
        return riff(chunks);
    }

    /** A PDF document, as if renamed to a photo. */
    public static byte[] pdf() {
        return "%PDF-1.7\n1 0 obj\n<< /Type /Catalog >>\nendobj\ntrailer\n<< /Root 1 0 R >>\n%%EOF\n"
                .getBytes(StandardCharsets.US_ASCII);
    }

    /** One of the committed animated images: {@code animated.png} or {@code animated.webp}. */
    public static byte[] resource(String name) {
        try (InputStream in = TestImages.class.getResourceAsStream("/photo/" + name)) {
            if (in == null) {
                throw new IllegalStateException("Missing test resource /photo/" + name);
            }
            return in.readAllBytes();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    // --- Byte helpers ---------------------------------------------------------------------------------

    /** Whether the bytes contain the ASCII text anywhere. */
    public static boolean contains(byte[] bytes, String text) {
        byte[] needle = text.getBytes(StandardCharsets.ISO_8859_1);
        outer:
        for (int i = 0; i <= bytes.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (bytes[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    /** The four-character codes of a WebP file's chunks, in order. */
    public static List<String> webpChunkTypes(byte[] webp) {
        return riffChunks(webp).stream()
                .map(chunk -> new String(chunk, 0, 4, StandardCharsets.ISO_8859_1))
                .toList();
    }

    static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }

    static byte[] pngChunk(String type, byte[] data) {
        byte[] typeBytes = type.getBytes(StandardCharsets.ISO_8859_1);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        return concat(
                ByteBuffer.allocate(4).putInt(data.length).array(),
                typeBytes,
                data,
                ByteBuffer.allocate(4).putInt((int) crc.getValue()).array());
    }

    private static int pngChunkOffset(byte[] png, String type) {
        int pos = 8;
        while (pos + 8 <= png.length) {
            int length = ByteBuffer.wrap(png, pos, 4).getInt();
            if (new String(png, pos + 4, 4, StandardCharsets.ISO_8859_1).equals(type)) {
                return pos;
            }
            pos += 12 + length;
        }
        throw new IllegalArgumentException("No " + type + " chunk");
    }

    /** A RIFF chunk: type, little-endian size, data and a pad byte when the size is odd. */
    static byte[] riffChunk(String type, byte[] data) {
        byte[] header = ByteBuffer.allocate(8)
                .order(ByteOrder.LITTLE_ENDIAN)
                .put(type.getBytes(StandardCharsets.ISO_8859_1))
                .putInt(data.length)
                .array();
        return concat(header, data, data.length % 2 == 1 ? new byte[1] : new byte[0]);
    }

    static byte[] vp8x(int flags, int width, int height) {
        byte[] data = new byte[10];
        data[0] = (byte) flags;
        put24(data, 4, width - 1);
        put24(data, 7, height - 1);
        return riffChunk("VP8X", data);
    }

    private static void put24(byte[] b, int pos, int value) {
        b[pos] = (byte) value;
        b[pos + 1] = (byte) (value >> 8);
        b[pos + 2] = (byte) (value >> 16);
    }

    /** Each chunk of a WebP file, header and padding included. */
    static List<byte[]> riffChunks(byte[] webp) {
        List<byte[]> chunks = new ArrayList<>();
        int pos = 12;
        while (pos + 8 <= webp.length) {
            int size = ByteBuffer.wrap(webp, pos + 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .getInt();
            int end = Math.min(webp.length, pos + 8 + size + (size & 1));
            chunks.add(Arrays.copyOfRange(webp, pos, end));
            pos = end;
        }
        return chunks;
    }

    static byte[] riff(List<byte[]> chunks) {
        byte[] body = concat(chunks.toArray(byte[][]::new));
        byte[] header = ByteBuffer.allocate(12)
                .order(ByteOrder.LITTLE_ENDIAN)
                .put("RIFF".getBytes(StandardCharsets.ISO_8859_1))
                .putInt(body.length + 4)
                .put("WEBP".getBytes(StandardCharsets.ISO_8859_1))
                .array();
        return concat(header, body);
    }
}
