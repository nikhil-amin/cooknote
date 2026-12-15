package com.nikhilamin.cooknote.photo;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Which photo store the settings choose, and that a wrong or incomplete choice stops startup with a
 * message that names the environment variable to fix.
 */
class PhotoStorageSelectionTest {

    @Configuration
    @EnableConfigurationProperties(PhotoStorageProperties.class)
    @Import({LocalPhotoStorage.class, S3PhotoStorageConfig.class, S3PhotoStorage.class})
    static class Storage {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Storage.class);

    @Test
    void localIsTheDefault(@TempDir Path folder) {
        runner.withPropertyValues("cooknote.photos.storage-dir=" + folder).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(LocalPhotoStorage.class);
            assertThat(context).doesNotHaveBean(S3PhotoStorage.class);
            assertThat(context).doesNotHaveBean(S3Client.class);
        });
    }

    @Test
    void s3NeedsNeitherAFolderNorMakesOne(@TempDir Path parent) {
        Path folder = parent.resolve("never-made");
        runner.withPropertyValues(
                        "cooknote.photos.storage=s3",
                        "cooknote.photos.s3.bucket=my-bucket",
                        "cooknote.photos.s3.region=ap-southeast-2")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(S3PhotoStorage.class);
                    assertThat(context).hasSingleBean(S3Client.class);
                    assertThat(context).doesNotHaveBean(LocalPhotoStorage.class);
                    assertThat(Files.exists(folder)).isFalse();
                });
    }

    @Test
    void s3WithoutABucketStopsStartupNamingTheSetting() {
        runner.withPropertyValues("cooknote.photos.storage=s3", "cooknote.photos.s3.region=ap-southeast-2")
                .run(context ->
                        assertThat(context).hasFailed().getFailure().hasStackTraceContaining("COOKNOTE_S3_BUCKET"));
    }

    @Test
    void s3WithoutARegionStopsStartupNamingTheSetting() {
        runner.withPropertyValues("cooknote.photos.storage=s3", "cooknote.photos.s3.bucket=my-bucket")
                .run(context ->
                        assertThat(context).hasFailed().getFailure().hasStackTraceContaining("COOKNOTE_S3_REGION"));
    }

    @Test
    void anUnknownValueStopsStartupNamingTheSetting() {
        runner.withPropertyValues("cooknote.photos.storage=gcs", "cooknote.photos.storage-dir=photos")
                .run(context ->
                        assertThat(context).hasFailed().getFailure().hasStackTraceContaining("COOKNOTE_PHOTO_STORAGE"));
    }

    @Test
    void localWithoutAFolderStopsStartupNamingTheSetting() {
        runner.run(context ->
                assertThat(context).hasFailed().getFailure().hasStackTraceContaining("COOKNOTE_PHOTO_STORAGE_DIR"));
    }
}
