package com.nikhilamin.cooknote.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nikhilamin.cooknote.photo.ImageHeaders.Format;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoDimensionsTooLargeException;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoInvalidImageException;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoTooLargeException;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoUnsupportedTypeException;
import com.nikhilamin.cooknote.photo.PhotoValidator.CheckedPhoto;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** One test per rule of research R3, in its order (FR-006 to FR-008). */
class PhotoValidatorTest {

    private final PhotoValidator validator = new PhotoValidator();

    // 1. Size

    @Test
    void exactlyFiveMebibytesIsAcceptedAndOneMoreByteIsRefused() {
        byte[] jpeg = TestImages.jpeg(64, 48);
        byte[] atLimit = Arrays.copyOf(jpeg, 5_242_880); // padded after the end of the image

        assertThat(validator.validate(atLimit, "image/jpeg").format()).isEqualTo(Format.JPEG);
        assertThatThrownBy(() -> validator.validate(Arrays.copyOf(jpeg, 5_242_881), "image/jpeg"))
                .isInstanceOf(PhotoTooLargeException.class)
                .hasMessage("PHOTO_TOO_LARGE");
    }

    // 2. Declared type

    @ParameterizedTest
    @ValueSource(strings = {"image/gif", "image/heic", "application/pdf", "text/plain", "image/jpg", ""})
    void declaredTypesOtherThanTheThreeAreRefused(String declared) {
        assertThatThrownBy(() -> validator.validate(TestImages.jpeg(10, 10), declared))
                .isInstanceOf(PhotoUnsupportedTypeException.class)
                .hasMessage("PHOTO_UNSUPPORTED_TYPE");
    }

    @Test
    void aMissingDeclaredTypeIsRefused() {
        assertThatThrownBy(() -> validator.validate(TestImages.jpeg(10, 10), null))
                .isInstanceOf(PhotoUnsupportedTypeException.class);
    }

    @Test
    void declaredTypesAreReadWithoutParametersOrCase() {
        assertThat(validator
                        .validate(TestImages.png(10, 10, false), "IMAGE/PNG; charset=binary")
                        .format())
                .isEqualTo(Format.PNG);
    }

    // 3. Content

    @Test
    void contentThatDoesNotMatchTheDeclaredTypeIsRefused() {
        assertThatThrownBy(() -> validator.validate(TestImages.png(10, 10, false), "image/jpeg"))
                .isInstanceOf(PhotoUnsupportedTypeException.class);
        assertThatThrownBy(() -> validator.validate(TestImages.jpeg(10, 10), "image/webp"))
                .isInstanceOf(PhotoUnsupportedTypeException.class);
    }

    @Test
    void aRenamedPdfIsRefused() {
        assertThatThrownBy(() -> validator.validate(TestImages.pdf(), "image/jpeg"))
                .isInstanceOf(PhotoUnsupportedTypeException.class);
    }

    // 4. Header: animation and parse failures

    @Test
    void animatedImagesAreRefused() {
        assertThatThrownBy(() -> validator.validate(TestImages.resource("animated.png"), "image/png"))
                .isInstanceOf(PhotoUnsupportedTypeException.class);
        assertThatThrownBy(() -> validator.validate(TestImages.resource("animated.webp"), "image/webp"))
                .isInstanceOf(PhotoUnsupportedTypeException.class);
    }

    @Test
    void anUnparseableHeaderIsAnInvalidImage() {
        byte[] cut = Arrays.copyOf(TestImages.png(10, 10, false), 20);

        assertThatThrownBy(() -> validator.validate(cut, "image/png"))
                .isInstanceOf(PhotoInvalidImageException.class)
                .hasMessage("PHOTO_INVALID_IMAGE");
    }

    // 5. Dimensions, from the header alone

    @Test
    void sidesUpTo12000PixelsAnd40MegapixelsAreAccepted() {
        CheckedPhoto wide = validator.validate(TestImages.pngClaiming(12_000, 3_000), "image/png");
        CheckedPhoto large = validator.validate(TestImages.pngClaiming(8_000, 5_000), "image/png");

        assertThat(wide.width()).isEqualTo(12_000);
        assertThat((long) large.width() * large.height()).isEqualTo(40_000_000L);
    }

    @Test
    void aSideOver12000PixelsIsRefused() {
        assertThatThrownBy(() -> validator.validate(TestImages.pngClaiming(12_001, 10), "image/png"))
                .isInstanceOf(PhotoDimensionsTooLargeException.class)
                .hasMessage("PHOTO_DIMENSIONS_TOO_LARGE");
        assertThatThrownBy(() -> validator.validate(TestImages.pngClaiming(10, 12_001), "image/png"))
                .isInstanceOf(PhotoDimensionsTooLargeException.class);
        assertThatThrownBy(() -> validator.validate(TestImages.webpClaiming(16_000, 16_000), "image/webp"))
                .isInstanceOf(PhotoDimensionsTooLargeException.class);
    }

    @Test
    void moreThan40MegapixelsIsRefused() {
        // One row more than exactly 40 megapixels.
        assertThatThrownBy(() -> validator.validate(TestImages.pngClaiming(8_000, 5_001), "image/png"))
                .isInstanceOf(PhotoDimensionsTooLargeException.class);
        assertThatThrownBy(() -> validator.validate(TestImages.pngClaiming(20_000, 20_000), "image/png"))
                .isInstanceOf(PhotoDimensionsTooLargeException.class);
    }

    @Test
    void anAcceptedPhotoReportsItsOrientation() {
        byte[] jpeg = TestImages.jpegWithExif(TestImages.quadrants(30, 20, false), 6);

        assertThat(validator.validate(jpeg, "image/jpeg")).isEqualTo(new CheckedPhoto(Format.JPEG, 30, 20, 6));
    }
}
