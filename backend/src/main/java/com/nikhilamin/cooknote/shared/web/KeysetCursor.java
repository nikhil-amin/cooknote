package com.nikhilamin.cooknote.shared.web;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Where the next page of a newest-first list starts: after the row with this time and ID (005
 * research R7, 006 research R7). Clients treat the encoded form, base64url of {@code <epoch
 * micros>.<id>}, as opaque.
 */
public record KeysetCursor(Instant time, UUID id) {

    /** At most 17 digits keeps the time well inside what PostgreSQL can store. */
    private static final Pattern CONTENT =
            Pattern.compile("(\\d{1,17})\\.([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})");

    public String encode() {
        String content = ChronoUnit.MICROS.between(Instant.EPOCH, time) + "." + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(content.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * The cursor in {@code text}; otherwise {@code null}, after adding a {@code cursor} field error
     * to {@code errors}.
     */
    public static @Nullable KeysetCursor decode(String text, List<FieldError> errors) {
        try {
            Matcher content = CONTENT.matcher(new String(Base64.getUrlDecoder().decode(text), StandardCharsets.UTF_8));
            if (content.matches()) {
                Instant time = Instant.EPOCH.plus(Long.parseLong(content.group(1)), ChronoUnit.MICROS);
                return new KeysetCursor(time, UUID.fromString(content.group(2)));
            }
        } catch (IllegalArgumentException ex) {
            // Not base64url.
        }
        errors.add(new FieldError("cursor", FieldError.INVALID, "This page link is not valid."));
        return null;
    }
}
