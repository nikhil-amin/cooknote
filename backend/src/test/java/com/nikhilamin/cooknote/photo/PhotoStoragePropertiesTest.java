package com.nikhilamin.cooknote.photo;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * The storage folder setting binds the way it is written in {@code .env.example}: a relative path
 * such as the default {@code ../data/photos} resolves against the working directory.
 */
class PhotoStoragePropertiesTest {

    @Configuration
    @EnableConfigurationProperties(PhotoStorageProperties.class)
    static class Settings {}

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withUserConfiguration(Settings.class);

    @Test
    void aRelativeFolderBindsAndResolvesAgainstTheWorkingDirectory() {
        runner.withPropertyValues("cooknote.photos.storage-dir=../data/photos").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(PhotoStorageProperties.class).root())
                    .isEqualTo(Path.of("../data/photos").toAbsolutePath().normalize());
        });
    }

    @Test
    void anAbsoluteFolderBindsAsGiven() {
        Path absolute =
                Path.of(System.getProperty("java.io.tmpdir"), "cooknote-photos").toAbsolutePath();
        runner.withPropertyValues("cooknote.photos.storage-dir=" + absolute).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(PhotoStorageProperties.class).root()).isEqualTo(absolute.normalize());
            assertThat(context.getBean(PhotoStorageProperties.class).sweepEnabled())
                    .isTrue();
        });
    }
}
