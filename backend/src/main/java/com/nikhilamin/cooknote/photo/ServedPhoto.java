package com.nikhilamin.cooknote.photo;

/** An image to send and how browsers may keep it (contracts/photos-api.md, research R10). */
record ServedPhoto(byte[] bytes, String cacheControl) {

    /** A public recipe's photo: browsers only, for at most 5 minutes (FR-023). */
    static final String PUBLIC_CACHE = "private, max-age=300";

    /** A private recipe's photo, served to its owner only: never stored. */
    static final String PRIVATE_CACHE = "private, no-store";

    @Override
    public String toString() {
        return "ServedPhoto[bytes=" + bytes.length + ", cacheControl=" + cacheControl + "]";
    }
}
