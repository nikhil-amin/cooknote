package com.nikhilamin.cooknote.photo;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.photo.ImageHeaders.Format;
import com.nikhilamin.cooknote.photo.ImageHeaders.Info;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Optional;
import java.util.Random;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Header parsing without a decoder (research R3, R4). */
class ImageHeadersTest {

    // --- Signatures ------------------------------------------------------------------------------------

    @Test
    void recognisesTheThreeSignatures() {
        assertThat(ImageHeaders.sniff(TestImages.jpeg(10, 10))).contains(Format.JPEG);
        assertThat(ImageHeaders.sniff(TestImages.png(10, 10, false))).contains(Format.PNG);
        assertThat(ImageHeaders.sniff(TestImages.webp(10, 10))).contains(Format.WEBP);
    }

    @Test
    void unknownAndEmptyInputAreUnknown() {
        assertThat(ImageHeaders.sniff(new byte[0])).isEmpty();
        assertThat(ImageHeaders.sniff(TestImages.pdf())).isEmpty();
        assertThat(ImageHeaders.sniff(new byte[] {(byte) 0xFF, (byte) 0xD8})).isEmpty();
        assertThat(ImageHeaders.sniff("RIFF0000WAVE".getBytes())).isEmpty();
        assertThat(ImageHeaders.parse(new byte[0])).isEmpty();
        assertThat(ImageHeaders.parse(TestImages.pdf())).isEmpty();
    }

    // --- Dimensions ------------------------------------------------------------------------------------

    @Test
    void readsJpegDimensionsFromABaselineFrame() {
        Info info = ImageHeaders.parse(TestImages.jpeg(321, 123)).orElseThrow();

        assertThat(info).isEqualTo(new Info(Format.JPEG, 321, 123, false, 1));
    }

    @Test
    void readsJpegDimensionsFromAProgressiveFrame() throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
            writer.setOutput(stream);
            writer.write(null, new IIOImage(TestImages.quadrants(77, 55, false), null, null), param);
        }
        byte[] progressive = out.toByteArray();
        assertThat(TestImages.contains(progressive, "ÿÂ")).isTrue(); // SOF2

        assertThat(ImageHeaders.parse(progressive))
                .hasValueSatisfying(info -> assertThat(info.width()).isEqualTo(77))
                .hasValueSatisfying(info -> assertThat(info.height()).isEqualTo(55));
    }

    @Test
    void readsPngDimensions() {
        assertThat(ImageHeaders.parse(TestImages.png(640, 480, true)))
                .contains(new Info(Format.PNG, 640, 480, false, 1));
        assertThat(ImageHeaders.parse(TestImages.pngClaiming(20_000, 20_000)))
                .contains(new Info(Format.PNG, 20_000, 20_000, false, 1));
    }

    @Test
    void readsLossyWebpDimensions() {
        byte[] lossy = TestImages.webp(300, 200);
        assertThat(TestImages.webpChunkTypes(lossy)).first().isEqualTo("VP8 ");

        assertThat(ImageHeaders.parse(lossy)).contains(new Info(Format.WEBP, 300, 200, false, 1));
    }

    @Test
    void readsLosslessWebpDimensions() {
        // A VP8L bitstream header: signature, then 14 bits each for width - 1 and height - 1.
        long bits = (300 - 1) | ((long) (200 - 1) << 14);
        byte[] data = {0x2F, (byte) bits, (byte) (bits >> 8), (byte) (bits >> 16), (byte) (bits >> 24), 0, 0};
        byte[] lossless = TestImages.riff(java.util.List.of(TestImages.riffChunk("VP8L", data)));

        assertThat(ImageHeaders.parse(lossless)).contains(new Info(Format.WEBP, 300, 200, false, 1));
    }

    @Test
    void readsExtendedWebpDimensions() {
        assertThat(ImageHeaders.parse(TestImages.webpClaiming(16_000, 16_000)))
                .contains(new Info(Format.WEBP, 16_000, 16_000, false, 1));
        assertThat(ImageHeaders.parse(TestImages.webp(TestImages.quadrants(50, 40, true))))
                .contains(new Info(Format.WEBP, 50, 40, false, 1));
    }

    // --- Animation -------------------------------------------------------------------------------------

    @Test
    void detectsAnimation() {
        assertThat(ImageHeaders.parse(TestImages.resource("animated.png")))
                .hasValueSatisfying(info -> assertThat(info.animated()).isTrue());
        assertThat(ImageHeaders.parse(TestImages.resource("animated.webp")))
                .hasValueSatisfying(info -> assertThat(info.animated()).isTrue());
    }

    @Test
    void stillImagesAreNotAnimated() {
        for (byte[] still :
                new byte[][] {TestImages.jpeg(10, 10), TestImages.png(10, 10, true), TestImages.webp(10, 10)}) {
            assertThat(ImageHeaders.parse(still))
                    .hasValueSatisfying(info -> assertThat(info.animated()).isFalse());
        }
    }

    // --- EXIF orientation ------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8})
    void readsOrientationFromJpegPngAndWebp(int orientation) {
        BufferedImage image = TestImages.quadrants(40, 30, false);

        assertThat(orientationOf(TestImages.jpegWithExif(image, orientation))).isEqualTo(orientation);
        assertThat(orientationOf(TestImages.pngWithExif(image, orientation))).isEqualTo(orientation);
        assertThat(orientationOf(TestImages.webpWithExif(image, orientation))).isEqualTo(orientation);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 9, 255})
    void anOutOfRangeOrientationIsUpright(int orientation) {
        BufferedImage image = TestImages.quadrants(40, 30, false);

        assertThat(orientationOf(TestImages.jpegWithExif(image, orientation))).isEqualTo(1);
        assertThat(orientationOf(TestImages.pngWithExif(image, orientation))).isEqualTo(1);
    }

    @Test
    void missingOrUnreadableExifIsUpright() {
        assertThat(orientationOf(TestImages.jpeg(20, 20))).isEqualTo(1);
        byte[] broken = TestImages.pngWithExif(TestImages.quadrants(20, 20, false), 6);
        // Spoil the TIFF byte-order mark inside the eXIf chunk.
        int at = indexOf(broken, "II*");
        broken[at] = 'X';

        assertThat(orientationOf(broken)).isEqualTo(1);
    }

    // --- Malformed input -------------------------------------------------------------------------------

    @Test
    void truncatedHeadersAreAParseFailure() {
        for (byte[] whole :
                new byte[][] {TestImages.jpeg(64, 64), TestImages.png(64, 64, false), TestImages.webp(64, 64)}) {
            // Every cut before the end of the size fields (30 bytes covers all three formats).
            for (int length = 0; length < 30; length++) {
                byte[] cut = Arrays.copyOf(whole, length);
                Optional<Info> info = ImageHeaders.parse(cut);
                assertThat(info).as("cut at %d", length).isEmpty();
            }
        }
    }

    @Test
    void garbageAfterASignatureNeverThrows() {
        Random random = new Random(1);
        byte[][] signatures = {
            {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF},
            {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'},
            {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'}
        };
        for (byte[] signature : signatures) {
            for (int round = 0; round < 2_000; round++) {
                byte[] noise = new byte[random.nextInt(200)];
                random.nextBytes(noise);
                byte[] input = TestImages.concat(signature, noise);
                ImageHeaders.parse(input); // must not throw
            }
        }
    }

    private static int orientationOf(byte[] image) {
        return ImageHeaders.parse(image).orElseThrow().orientation();
    }

    private static int indexOf(byte[] bytes, String text) {
        byte[] needle = text.getBytes();
        for (int i = 0; i <= bytes.length - needle.length; i++) {
            if (Arrays.equals(bytes, i, i + needle.length, needle, 0, needle.length)) {
                return i;
            }
        }
        throw new IllegalArgumentException(text);
    }
}
