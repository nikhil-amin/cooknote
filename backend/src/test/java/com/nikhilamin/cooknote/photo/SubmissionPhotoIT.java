package com.nikhilamin.cooknote.photo;

import static com.nikhilamin.cooknote.photo.PhotoTestSupport.fetch;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.files;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.multipart;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.thumbnailPath;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import com.nikhilamin.cooknote.photo.PhotoTestSupport.Part;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** The photo of an unfinished entry (FR-003, FR-006, FR-017; 010 research R4, R5). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class SubmissionPhotoIT {

    private static final String ENTRY = "{\"title\":\"Dal\",\"ingredients\":\"1 cup dal\",\"method\":\"Boil.\"}";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PhotoStorageProperties storage;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private PasswordEncoder encoder;

    private static Response add(ApiClient client, Part photo) {
        return multipart(client, "POST", "/api/v1/submissions", Part.json("entry", ENTRY), photo);
    }

    private static Part jpeg(int width) {
        return Part.photo(TestImages.jpeg(width, 120), "image/jpeg");
    }

    private UUID created(Response response) {
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return UUID.fromString(response.json().path("id").asString());
    }

    private UUID entryPhoto(UUID submission) {
        return jdbc.queryForObject("SELECT id FROM submission_photo WHERE submission_id = ?", UUID.class, submission);
    }

    private String folder(UUID submission) {
        return jdbc.queryForObject(
                "SELECT planned_recipe_id::text FROM submission WHERE id = ?", String.class, submission);
    }

    private static List<String> expectedFiles(String folder, UUID photo) {
        return List.of(folder + "/" + photo + "-display.webp", folder + "/" + photo + "-thumbnail.webp");
    }

    @Test
    void thePhotoIsStoredForTheOwnerOnlyAndMovesToTheRecipeWithoutMovingFiles() {
        try (User owner = newUser(port, jdbc, "Photographer");
                User other = newUser(port, jdbc, "Peeker");
                ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, encoder, "Warden")) {
            Response response = add(owner.client(), jpeg(160));
            UUID id = created(response);
            UUID photo = entryPhoto(id);
            String folder = folder(id);

            assertThat(response.json().path("photo").path("thumbnailUrl").asString())
                    .isEqualTo(thumbnailPath(photo));
            assertThat(files(storage, owner.id())).isEqualTo(expectedFiles(folder, photo));
            assertThat(fetch(port, thumbnailPath(photo), owner.client()).status())
                    .isEqualTo(200);
            assertThat(fetch(port, thumbnailPath(photo), other.client()).status())
                    .isEqualTo(404);
            assertThat(fetch(port, thumbnailPath(photo), admin).status()).isEqualTo(404);
            assertThat(fetch(port, thumbnailPath(photo), null).status()).isEqualTo(404);

            SubmissionTestSupport.runAnalysis(jdbc, worker, id);

            UUID recipe = SubmissionTestSupport.recipeIdOf(jdbc, id);
            assertThat(recipe).hasToString(folder);
            assertThat(PhotoTestSupport.photoIdOf(jdbc, recipe)).contains(photo);
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM submission_photo WHERE submission_id = ?", Integer.class, id))
                    .isZero();
            assertThat(files(storage, owner.id())).isEqualTo(expectedFiles(folder, photo));
            assertThat(fetch(port, thumbnailPath(photo), owner.client()).status())
                    .isEqualTo(200);
        }
    }

    @Test
    void aRefusedPhotoStoresNothing() {
        try (User owner = newUser(port, jdbc, "Refused")) {
            for (Part part : List.of(
                    Part.photo(TestImages.pdf(), "image/jpeg"),
                    Part.photo(TestImages.truncatedJpeg(), "image/jpeg"),
                    Part.photo(new byte[5 * 1024 * 1024 + 1], "image/jpeg"))) {
                Response response = add(owner.client(), part);

                assertThat(response.status()).as(response.body()).isBetween(400, 415);
                assertThat(response.code()).startsWith("PHOTO_");
            }

            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM submission WHERE owner_id = ?", Integer.class, owner.id()))
                    .isZero();
            assertThat(files(storage, owner.id())).isEmpty();
        }
    }

    @Test
    void thePhotoCanBeReplacedRemovedAndGoesWithTheEntry() {
        try (User owner = newUser(port, jdbc, "Changer")) {
            UUID id = created(add(owner.client(), jpeg(160)));
            UUID first = entryPhoto(id);
            String folder = folder(id);
            String path = "/api/v1/submissions/" + id;
            String base = "{\"title\":\"Dal\",\"ingredients\":\"1 cup dal\",\"method\":\"Boil.\",\"version\":";

            Response both = multipart(
                    owner.client(), "PUT", path, Part.json("entry", base + "0,\"removePhoto\":true}"), jpeg(80));
            assertThat(both.status()).isEqualTo(400);
            Response refused = multipart(
                    owner.client(),
                    "PUT",
                    path,
                    Part.json("entry", base + "0}"),
                    Part.photo(TestImages.pdf(), "image/jpeg"));
            assertThat(refused.code()).startsWith("PHOTO_");
            assertThat(entryPhoto(id)).isEqualTo(first);

            Response replaced = multipart(owner.client(), "PUT", path, Part.json("entry", base + "0}"), jpeg(80));
            assertThat(replaced.status()).as(replaced.body()).isEqualTo(200);
            UUID second = entryPhoto(id);
            assertThat(second).isNotEqualTo(first);
            assertThat(files(storage, owner.id())).isEqualTo(expectedFiles(folder, second));

            Response removed =
                    multipart(owner.client(), "PUT", path, Part.json("entry", base + "1,\"removePhoto\":true}"));
            assertThat(removed.status()).as(removed.body()).isEqualTo(200);
            assertThat(removed.json().path("photo").isNull()).isTrue();
            assertThat(files(storage, owner.id())).isEmpty();

            assertThat(multipart(owner.client(), "PUT", path, Part.json("entry", base + "2}"), jpeg(160))
                            .status())
                    .isEqualTo(200);
            assertThat(owner.client().delete(path).status()).isEqualTo(204);
            assertThat(files(storage, owner.id())).isEmpty();
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM submission_photo WHERE submission_id = ?", Integer.class, id))
                    .isZero();
        }
    }
}
