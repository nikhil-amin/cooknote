package com.nikhilamin.cooknote.photo;

import static com.nikhilamin.cooknote.photo.PhotoTestSupport.displayPath;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.fetch;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.putPhoto;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.servedImage;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * SC-002: a phone photo of about 5 MB is ready to view within 5 seconds for 95% of uploads, measured
 * from the start of the upload until its display version can be fetched.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class PhotoPerformanceIT {

    private static final int RUNS = 20;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void aCameraPhotoIsReadyWithinFiveSeconds() {
        byte[] camera = TestImages.cameraJpeg();
        assertThat(camera.length).isGreaterThan(4 * 1024 * 1024);

        try (User owner = newUser(port, jdbc, "PhotoSpeed")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            List<Long> millis = new ArrayList<>();
            for (int run = 0; run < RUNS; run++) {
                long start = System.nanoTime();
                Response response = putPhoto(owner.client(), recipe, camera, "image/jpeg");
                assertThat(response.status()).as(response.body()).isEqualTo(200);
                UUID photo = PhotoTestSupport.photoIdOf(jdbc, recipe).orElseThrow();
                servedImage(fetch(port, displayPath(photo), owner.client()));
                millis.add((System.nanoTime() - start) / 1_000_000);
            }

            System.out.println("Photo upload until viewable, ms (" + camera.length + " bytes): " + millis);
            Collections.sort(millis);
            long p95 = millis.get((int) Math.ceil(RUNS * 0.95) - 1);
            System.out.println("Photo upload until viewable, 95th percentile ms: " + p95);
            assertThat(p95).as("95th percentile ms").isLessThan(5000);
        }
    }
}
