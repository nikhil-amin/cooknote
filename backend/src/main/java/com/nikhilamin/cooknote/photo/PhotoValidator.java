package com.nikhilamin.cooknote.photo;

import com.nikhilamin.cooknote.photo.ImageHeaders.Format;
import com.nikhilamin.cooknote.photo.ImageHeaders.Info;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoDimensionsTooLargeException;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoInvalidImageException;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoTooLargeException;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoUnsupportedTypeException;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * The checks an upload passes before any decoder sees it (FR-006 to FR-008, research R3 steps 1–5),
 * in order, stopping at the first failure. The limits are constants, not settings (Constitution II).
 */
@Component
class PhotoValidator {

    /** 5 MiB (FR-006). */
    static final long MAX_BYTES = 5L * 1024 * 1024;

    /** Each side (research R3). */
    static final int MAX_SIDE = 12_000;

    /** Width × height: every common phone camera fits; a 5 MB file claiming more is a bomb (R3). */
    static final long MAX_PIXELS = 40_000_000L;

    /** What the checks found, for the processor. */
    record CheckedPhoto(Format format, int width, int height, int orientation) {}

    CheckedPhoto validate(byte[] bytes, @Nullable String declaredType) {
        if (bytes.length > MAX_BYTES) {
            throw new PhotoTooLargeException();
        }
        Format declared = ImageHeaders.Format.ofMediaType(mediaType(declaredType))
                .orElseThrow(PhotoUnsupportedTypeException::new);
        Format actual = ImageHeaders.sniff(bytes).orElseThrow(PhotoUnsupportedTypeException::new);
        if (actual != declared) {
            throw new PhotoUnsupportedTypeException();
        }
        Info info = ImageHeaders.parse(bytes).orElseThrow(PhotoInvalidImageException::new);
        if (info.animated()) {
            throw new PhotoUnsupportedTypeException();
        }
        if (info.width() > MAX_SIDE || info.height() > MAX_SIDE || (long) info.width() * info.height() > MAX_PIXELS) {
            throw new PhotoDimensionsTooLargeException();
        }
        return new CheckedPhoto(info.format(), info.width(), info.height(), info.orientation());
    }

    /** The media type without parameters, in lower case. */
    private static String mediaType(@Nullable String declared) {
        if (declared == null) {
            return "";
        }
        int semicolon = declared.indexOf(';');
        return (semicolon < 0 ? declared : declared.substring(0, semicolon))
                .trim()
                .toLowerCase(Locale.ROOT);
    }
}
