package com.nikhilamin.cooknote.photo;

/**
 * The two WebP versions of an accepted photo and the display version's pixel size (research R5).
 * Encoded from pixels only, so no metadata of the upload is in either (FR-009).
 */
public record ProcessedPhoto(byte[] display, byte[] thumbnail, int width, int height) {

    @Override
    public String toString() {
        // Never the bytes.
        return "ProcessedPhoto[width=" + width + ", height=" + height + ", displayBytes=" + display.length
                + ", thumbnailBytes=" + thumbnail.length + "]";
    }
}
