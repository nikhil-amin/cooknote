package com.nikhilamin.cooknote.recipe.dto;

import java.util.UUID;

/**
 * A recipe's photo as clients see it (008 contracts/photos-api.md, research R15): the addresses of
 * its two versions and the display version's pixel size, so space can be reserved while it loads.
 * The addresses are built here only, so their format lives in one place.
 */
public record RecipePhoto(String thumbnailUrl, String displayUrl, int width, int height) {

    public static final String PHOTOS_PATH = "/api/v1/photos/";

    public static RecipePhoto of(UUID photoId, int width, int height) {
        return new RecipePhoto(PHOTOS_PATH + photoId + "/thumbnail", PHOTOS_PATH + photoId + "/display", width, height);
    }
}
