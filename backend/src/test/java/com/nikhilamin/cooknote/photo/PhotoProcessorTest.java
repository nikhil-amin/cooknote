package com.nikhilamin.cooknote.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.luciad.imageio.webp.WebPImageReaderSpi;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoInvalidImageException;
import com.nikhilamin.cooknote.photo.PhotoErrors.PhotoProcessingBusyException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Decoding, orientation, resizing, encoding and the concurrency bound (research R3–R5, R14). */
class PhotoProcessorTest {

    private final PhotoValidator validator = new PhotoValidator();
    private final PhotoProcessor processor = new PhotoProcessor();

    private ProcessedPhoto process(byte[] bytes, String type) {
        return processor.process(bytes, validator.validate(bytes, type));
    }

    static BufferedImage decodeWebp(byte[] webp) throws Exception {
        assertThat(ImageHeaders.sniff(webp)).contains(ImageHeaders.Format.WEBP);
        ImageReader reader = new WebPImageReaderSpi().createReaderInstance();
        try {
            reader.setInput(new MemoryCacheImageInputStream(new ByteArrayInputStream(webp)));
            return reader.read(0);
        } finally {
            reader.dispose();
        }
    }

    // --- Refused at decoding ---------------------------------------------------------------------------

    @Test
    void aTruncatedJpegIsAnInvalidImage() {
        byte[] truncated = TestImages.truncatedJpeg();

        assertThatThrownBy(() -> process(truncated, "image/jpeg"))
                .isInstanceOf(PhotoInvalidImageException.class)
                .hasMessage("PHOTO_INVALID_IMAGE");
    }

    @Test
    void anUndecodableFileWithAValidHeaderIsAnInvalidImage() {
        // Header says 1000 × 1000 but the image data is far too short.
        byte[] png = TestImages.pngClaiming(1_000, 1_000);

        assertThatThrownBy(() -> process(png, "image/png")).isInstanceOf(PhotoInvalidImageException.class);
    }

    // --- Sizes -----------------------------------------------------------------------------------------

    @Test
    void makesADisplayVersionOfAtMost1600AndAThumbnailOfAtMost400KeepingTheAspectRatio() throws Exception {
        ProcessedPhoto photo = process(TestImages.jpeg(3200, 2400), "image/jpeg");

        assertThat(photo.width()).isEqualTo(1600);
        assertThat(photo.height()).isEqualTo(1200);
        BufferedImage display = decodeWebp(photo.display());
        BufferedImage thumbnail = decodeWebp(photo.thumbnail());
        assertThat(display.getWidth()).isEqualTo(1600);
        assertThat(display.getHeight()).isEqualTo(1200);
        assertThat(thumbnail.getWidth()).isEqualTo(400);
        assertThat(thumbnail.getHeight()).isEqualTo(300);
    }

    @Test
    void portraitImagesAreLimitedByTheirHeight() throws Exception {
        ProcessedPhoto photo = process(TestImages.png(900, 2000, false), "image/png");

        assertThat(photo.width()).isEqualTo(720);
        assertThat(photo.height()).isEqualTo(1600);
        BufferedImage thumbnail = decodeWebp(photo.thumbnail());
        assertThat(thumbnail.getWidth()).isEqualTo(180);
        assertThat(thumbnail.getHeight()).isEqualTo(400);
    }

    @Test
    void smallImagesAreNotEnlarged() throws Exception {
        ProcessedPhoto photo = process(TestImages.webp(320, 200), "image/webp");

        assertThat(photo.width()).isEqualTo(320);
        assertThat(photo.height()).isEqualTo(200);
        assertThat(decodeWebp(photo.thumbnail()).getWidth()).isEqualTo(320);
    }

    @Test
    void largeImagesAreSubsampledWhileReadingAndStillReachTheDisplaySize() throws Exception {
        ProcessedPhoto photo = process(TestImages.jpeg(9000, 3000), "image/jpeg");

        assertThat(photo.width()).isEqualTo(1600);
        assertThat(photo.height()).isEqualTo(533);
    }

    // --- Orientation -----------------------------------------------------------------------------------

    /**
     * Stores a 200 × 100 image whose red corner is where an upright view's top-left comes from for
     * this orientation, then checks the output is upright: red at the top-left, blue elsewhere, and
     * the sides swapped for 5–8.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8})
    void everyOrientationEndsUpright(int orientation) throws Exception {
        int w = 200;
        int h = 100;
        BufferedImage stored = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = stored.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, w, h);
        g.setColor(Color.RED);
        boolean right = orientation == 2 || orientation == 3 || orientation == 7 || orientation == 8;
        boolean bottom = orientation == 3 || orientation == 4 || orientation == 6 || orientation == 7;
        g.fillRect(right ? w - 40 : 0, bottom ? h - 40 : 0, 40, 40);
        g.dispose();

        ProcessedPhoto photo = process(TestImages.jpegWithExif(stored, orientation), "image/jpeg");

        BufferedImage display = decodeWebp(photo.display());
        boolean swapped = orientation >= 5;
        assertThat(display.getWidth()).isEqualTo(swapped ? h : w);
        assertThat(display.getHeight()).isEqualTo(swapped ? w : h);
        assertThat(isRed(display.getRGB(5, 5))).as("top-left").isTrue();
        assertThat(isRed(display.getRGB(display.getWidth() - 5, display.getHeight() - 5)))
                .as("bottom-right")
                .isFalse();
        assertThat(isRed(display.getRGB(display.getWidth() - 5, 5)))
                .as("top-right")
                .isFalse();
        assertThat(isRed(display.getRGB(5, display.getHeight() - 5)))
                .as("bottom-left")
                .isFalse();
    }

    @Test
    void orientationIsAlsoReadFromPngAndWebp() throws Exception {
        BufferedImage stored = TestImages.quadrants(200, 100, false); // red top-left, yellow bottom-right

        for (byte[] input : List.of(TestImages.pngWithExif(stored, 3), TestImages.webpWithExif(stored, 3))) {
            String type = ImageHeaders.sniff(input).orElseThrow().mediaType();
            BufferedImage display = decodeWebp(process(input, type).display());
            Color topLeft = new Color(display.getRGB(5, 5));
            assertThat(topLeft.getRed()).isGreaterThan(200);
            assertThat(topLeft.getGreen()).isGreaterThan(200); // yellow, from the bottom-right
            assertThat(topLeft.getBlue()).isLessThan(60);
        }
    }

    private static boolean isRed(int argb) {
        Color c = new Color(argb);
        return c.getRed() > 180 && c.getGreen() < 80 && c.getBlue() < 80;
    }

    // --- Alpha and metadata ----------------------------------------------------------------------------

    @Test
    void pngTransparencyIsKept() throws Exception {
        ProcessedPhoto photo = process(TestImages.png(200, 100, true), "image/png");

        BufferedImage display = decodeWebp(photo.display());
        assertThat(display.getColorModel().hasAlpha()).isTrue();
        int alpha = display.getRGB(5, 5) >>> 24;
        assertThat(alpha).isBetween(100, 160); // the half-transparent red quadrant
        assertThat(display.getRGB(195, 95) >>> 24).isEqualTo(255);
    }

    @Test
    void opaqueImagesHaveNoAlpha() throws Exception {
        ProcessedPhoto photo = process(TestImages.jpeg(200, 100), "image/jpeg");

        assertThat(TestImages.webpChunkTypes(photo.display())).doesNotContain("ALPH");
    }

    @Test
    void noMetadataSurvives() {
        BufferedImage image = TestImages.quadrants(300, 200, false);
        for (byte[] input : List.of(
                TestImages.jpegWithExif(image, 6),
                TestImages.pngWithExif(image, 6),
                TestImages.webpWithExif(image, 6))) {
            String type = ImageHeaders.sniff(input).orElseThrow().mediaType();
            assertThat(TestImages.contains(input, TestImages.CAMERA_MAKE)).isTrue();

            ProcessedPhoto photo = process(input, type);

            for (byte[] output : List.of(photo.display(), photo.thumbnail())) {
                assertThat(TestImages.webpChunkTypes(output)).doesNotContain("EXIF", "XMP ", "ICCP");
                assertThat(TestImages.contains(output, TestImages.CAMERA_MAKE)).isFalse();
                assertThat(TestImages.contains(output, "Exif")).isFalse();
            }
        }
    }

    @Test
    void theThumbnailIsAtMostATenthOfTheDisplayVersion() {
        byte[] camera = TestImages.cameraJpeg();
        assertThat(camera.length).isBetween(3_000_000, 5_242_880);

        ProcessedPhoto photo = process(camera, "image/jpeg");

        assertThat(photo.thumbnail().length * 10).isLessThanOrEqualTo(photo.display().length);
    }

    @Test
    void toStringHasNoBytes() {
        ProcessedPhoto photo = new ProcessedPhoto(new byte[] {1, 2, 3}, new byte[] {4}, 10, 20);

        assertThat(photo.toString()).isEqualTo("ProcessedPhoto[width=10, height=20, displayBytes=3, thumbnailBytes=1]");
    }

    // --- At most two at once ---------------------------------------------------------------------------

    @Test
    void atMostTwoJobsRunAtOnce() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger running = new AtomicInteger();
        AtomicInteger started = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            List<Future<Integer>> jobs = List.of(
                    pool.submit(() -> blocking(running, started, release)),
                    pool.submit(() -> blocking(running, started, release)),
                    pool.submit(() -> blocking(running, started, release)));
            waitUntil(() -> started.get() == 2);
            Thread.sleep(200);
            assertThat(started.get()).as("the third job waits").isEqualTo(2);

            release.countDown();
            for (Future<Integer> job : jobs) {
                assertThat(job.get(5, TimeUnit.SECONDS)).isLessThanOrEqualTo(2);
            }
            assertThat(started.get()).isEqualTo(3);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aJobThatWaitsTooLongIsRefusedAsBusyAndLeavesThePermitsAlone() throws Exception {
        PhotoProcessor impatient = new PhotoProcessor(Duration.ofMillis(200));
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger running = new AtomicInteger();
        AtomicInteger started = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> holders = List.of(
                    pool.submit(() -> blocking(impatient, running, started, release)),
                    pool.submit(() -> blocking(impatient, running, started, release)));
            waitUntil(() -> started.get() == 2);

            assertThatThrownBy(() -> impatient.withPermit(() -> 1))
                    .isInstanceOf(PhotoProcessingBusyException.class)
                    .hasMessage("PHOTO_PROCESSING_BUSY");

            release.countDown();
            for (Future<Integer> holder : holders) {
                holder.get(5, TimeUnit.SECONDS);
            }
            // The refused job took no permit, so both are free again.
            assertThat(impatient.withPermit(() -> 42)).isEqualTo(42);
            assertThat(impatient.withPermit(() -> 43)).isEqualTo(43);
        } finally {
            pool.shutdownNow();
        }
    }

    private Integer blocking(AtomicInteger running, AtomicInteger started, CountDownLatch release) {
        return blocking(processor, running, started, release);
    }

    private static Integer blocking(
            PhotoProcessor processor, AtomicInteger running, AtomicInteger started, CountDownLatch release) {
        return processor.withPermit(() -> {
            int now = running.incrementAndGet();
            started.incrementAndGet();
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            running.decrementAndGet();
            return now;
        });
    }

    private static void waitUntil(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Condition not reached in time");
            }
            Thread.sleep(10);
        }
    }
}
