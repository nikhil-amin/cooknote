package com.nikhilamin.cooknote.photo;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

/**
 * Reads what the checks need from an image's own header bytes, without any decoder (research R3,
 * R4): the format from its signature, the pixel size, whether it is animated and its EXIF
 * orientation. Every read is bounds-checked; malformed input gives an empty result, never an
 * exception.
 */
final class ImageHeaders {

    private ImageHeaders() {}

    /** The three accepted formats and their declared types (FR-006). */
    enum Format {
        JPEG("image/jpeg"),
        PNG("image/png"),
        WEBP("image/webp");

        private final String mediaType;

        Format(String mediaType) {
            this.mediaType = mediaType;
        }

        String mediaType() {
            return mediaType;
        }

        static Optional<Format> ofMediaType(String mediaType) {
            return Arrays.stream(values())
                    .filter(format -> format.mediaType.equals(mediaType))
                    .findFirst();
        }
    }

    /** What the header says. {@code orientation} is the EXIF value 1–8; 1 when absent or unreadable. */
    record Info(Format format, int width, int height, boolean animated, int orientation) {}

    static final int ORIENTATION_UPRIGHT = 1;

    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final byte[] EXIF_PREFIX = {'E', 'x', 'i', 'f', 0, 0};
    private static final int EXIF_ORIENTATION_TAG = 0x0112;

    /** The format the content's signature shows, whatever was declared (research R3 step 3). */
    static Optional<Format> sniff(byte[] bytes) {
        if (bytes.length >= 3 && u8(bytes, 0) == 0xFF && u8(bytes, 1) == 0xD8 && u8(bytes, 2) == 0xFF) {
            return Optional.of(Format.JPEG);
        }
        if (bytes.length >= PNG_SIGNATURE.length
                && Arrays.equals(bytes, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length)) {
            return Optional.of(Format.PNG);
        }
        if (bytes.length >= 12
                && ascii(bytes, 0, 4).equals("RIFF")
                && ascii(bytes, 8, 4).equals("WEBP")) {
            return Optional.of(Format.WEBP);
        }
        return Optional.empty();
    }

    /** The header of a JPEG, PNG or WebP image; empty when it is unknown, truncated or malformed. */
    static Optional<Info> parse(byte[] bytes) {
        Optional<Format> format = sniff(bytes);
        if (format.isEmpty()) {
            return Optional.empty();
        }
        try {
            Info info = switch (format.get()) {
                case JPEG -> jpeg(bytes);
                case PNG -> png(bytes);
                case WEBP -> webp(bytes);
            };
            if (info.width() < 1 || info.height() < 1) {
                return Optional.empty();
            }
            return Optional.of(info);
        } catch (Malformed ex) {
            return Optional.empty();
        }
    }

    // --- JPEG: markers up to the first start-of-frame ---------------------------------------------

    private static Info jpeg(byte[] b) {
        int orientation = ORIENTATION_UPRIGHT;
        int pos = 2;
        while (true) {
            if (u8(b, pos) != 0xFF) {
                throw new Malformed();
            }
            while (u8(b, pos) == 0xFF) {
                pos++; // fill bytes
            }
            int marker = u8(b, pos);
            pos++;
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                continue; // markers without a length
            }
            if (marker == 0xD9 || marker == 0xDA) {
                throw new Malformed(); // end of image or scan data before any frame header
            }
            int length = u16be(b, pos);
            if (length < 2) {
                throw new Malformed();
            }
            int data = pos + 2;
            int end = pos + length;
            check(b, end);
            if (marker == 0xE1 && orientation == ORIENTATION_UPRIGHT && startsWith(b, data, end, EXIF_PREFIX)) {
                orientation = orientationOrUpright(b, data + EXIF_PREFIX.length, end);
            }
            if (isStartOfFrame(marker)) {
                int height = u16be(b, data + 1);
                int width = u16be(b, data + 3);
                return new Info(Format.JPEG, width, height, false, orientation);
            }
            pos = end;
        }
    }

    /** SOF0–SOF15 except DHT (C4), JPG (C8) and DAC (CC). */
    private static boolean isStartOfFrame(int marker) {
        return marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC;
    }

    // --- PNG: IHDR, then chunks up to the first IDAT ------------------------------------------------

    private static Info png(byte[] b) {
        int pos = PNG_SIGNATURE.length;
        if (u32be(b, pos) != 13 || !ascii(b, pos + 4, 4).equals("IHDR")) {
            throw new Malformed();
        }
        long width = u32be(b, pos + 8);
        long height = u32be(b, pos + 12);
        if (width > Integer.MAX_VALUE || height > Integer.MAX_VALUE) {
            throw new Malformed();
        }
        pos += 8 + 13 + 4;
        boolean animated = false;
        int orientation = ORIENTATION_UPRIGHT;
        while (true) {
            long length = u32be(b, pos);
            String type = ascii(b, pos + 4, 4);
            int data = pos + 8;
            if (length > b.length - data) {
                throw new Malformed();
            }
            int end = data + (int) length;
            if (type.equals("IDAT")) {
                return new Info(Format.PNG, (int) width, (int) height, animated, orientation);
            }
            if (type.equals("acTL")) {
                animated = true;
            } else if (type.equals("eXIf")) {
                orientation = orientationOrUpright(b, data, end);
            } else if (type.equals("IEND")) {
                throw new Malformed(); // no image data
            }
            pos = end + 4; // CRC
        }
    }

    // --- WebP: RIFF chunks ---------------------------------------------------------------------------

    private static Info webp(byte[] b) {
        int riffEnd = (int) Math.min(b.length, 8 + u32le(b, 4));
        int pos = 12;
        String first = ascii(b, pos, 4);
        int firstData = pos + 8;
        int width;
        int height;
        boolean animated = false;
        switch (first) {
            case "VP8 " -> {
                if (u8(b, firstData + 3) != 0x9D || u8(b, firstData + 4) != 0x01 || u8(b, firstData + 5) != 0x2A) {
                    throw new Malformed();
                }
                width = u16le(b, firstData + 6) & 0x3FFF;
                height = u16le(b, firstData + 8) & 0x3FFF;
            }
            case "VP8L" -> {
                if (u8(b, firstData) != 0x2F) {
                    throw new Malformed();
                }
                long bits = u32le(b, firstData + 1);
                width = (int) (bits & 0x3FFF) + 1;
                height = (int) ((bits >> 14) & 0x3FFF) + 1;
            }
            case "VP8X" -> {
                animated = (u8(b, firstData) & 0x02) != 0;
                width = u24le(b, firstData + 4) + 1;
                height = u24le(b, firstData + 7) + 1;
            }
            default -> throw new Malformed();
        }
        int orientation = ORIENTATION_UPRIGHT;
        while (pos + 8 <= riffEnd) {
            String type = ascii(b, pos, 4);
            long size = u32le(b, pos + 4);
            int data = pos + 8;
            if (size > riffEnd - data) {
                break; // a truncated trailing chunk: the decoder decides whether the image is usable
            }
            int end = data + (int) size;
            if (type.equals("ANIM") || type.equals("ANMF")) {
                animated = true;
            } else if (type.equals("EXIF")) {
                int tiff = startsWith(b, data, end, EXIF_PREFIX) ? data + EXIF_PREFIX.length : data;
                orientation = orientationOrUpright(b, tiff, end);
            }
            pos = end + (int) (size & 1); // chunks are padded to an even size
        }
        return new Info(Format.WEBP, width, height, animated, orientation);
    }

    // --- EXIF (TIFF structure): the orientation tag of the first image directory -------------------

    /** Orientation 1–8 from TIFF-structured EXIF in {@code b[start, end)}; anything else is upright. */
    private static int orientationOrUpright(byte[] b, int start, int end) {
        try {
            return orientation(b, start, end);
        } catch (Malformed ex) {
            return ORIENTATION_UPRIGHT;
        }
    }

    private static int orientation(byte[] b, int start, int end) {
        check(b, end);
        boolean little;
        String order = ascii(b, start, 2);
        if (order.equals("II")) {
            little = true;
        } else if (order.equals("MM")) {
            little = false;
        } else {
            return ORIENTATION_UPRIGHT;
        }
        if (u16(b, start + 2, little, end) != 42) {
            return ORIENTATION_UPRIGHT;
        }
        long ifd = u32(b, start + 4, little, end);
        if (ifd > end - start) {
            return ORIENTATION_UPRIGHT;
        }
        int dir = start + (int) ifd;
        int count = u16(b, dir, little, end);
        for (int i = 0; i < count; i++) {
            int entry = dir + 2 + i * 12;
            if (u16(b, entry, little, end) == EXIF_ORIENTATION_TAG) {
                int type = u16(b, entry + 2, little, end);
                int value = type == 3 ? u16(b, entry + 8, little, end) : -1; // SHORT
                return value >= 1 && value <= 8 ? value : ORIENTATION_UPRIGHT;
            }
        }
        return ORIENTATION_UPRIGHT;
    }

    // --- Bounds-checked reads ---------------------------------------------------------------------------

    /** Malformed input; caught inside this class only. */
    private static final class Malformed extends RuntimeException {
        Malformed() {
            super(null, null, false, false);
        }
    }

    private static void check(byte[] b, int end) {
        if (end < 0 || end > b.length) {
            throw new Malformed();
        }
    }

    private static int u8(byte[] b, int pos) {
        if (pos < 0 || pos >= b.length) {
            throw new Malformed();
        }
        return b[pos] & 0xFF;
    }

    private static int u16be(byte[] b, int pos) {
        return (u8(b, pos) << 8) | u8(b, pos + 1);
    }

    private static int u16le(byte[] b, int pos) {
        return u8(b, pos) | (u8(b, pos + 1) << 8);
    }

    private static int u24le(byte[] b, int pos) {
        return u8(b, pos) | (u8(b, pos + 1) << 8) | (u8(b, pos + 2) << 16);
    }

    private static long u32be(byte[] b, int pos) {
        return ((long) u16be(b, pos) << 16) | u16be(b, pos + 2);
    }

    private static long u32le(byte[] b, int pos) {
        return u16le(b, pos) | ((long) u16le(b, pos + 2) << 16);
    }

    /** A TIFF value that must also lie before {@code end}. */
    private static int u16(byte[] b, int pos, boolean little, int end) {
        if (pos + 2 > end) {
            throw new Malformed();
        }
        return little ? u16le(b, pos) : u16be(b, pos);
    }

    private static long u32(byte[] b, int pos, boolean little, int end) {
        if (pos + 4 > end) {
            throw new Malformed();
        }
        return little ? u32le(b, pos) : u32be(b, pos);
    }

    private static String ascii(byte[] b, int pos, int length) {
        check(b, pos + length);
        if (pos < 0) {
            throw new Malformed();
        }
        return new String(b, pos, length, StandardCharsets.ISO_8859_1);
    }

    private static boolean startsWith(byte[] b, int pos, int end, byte[] prefix) {
        return end - pos >= prefix.length
                && pos >= 0
                && end <= b.length
                && Arrays.equals(b, pos, pos + prefix.length, prefix, 0, prefix.length);
    }
}
