package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.recipeIdOf;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.photo.PhotoTestSupport;
import com.nikhilamin.cooknote.photo.PhotoTestSupport.Part;
import com.nikhilamin.cooknote.submission.SubmissionRepository.Claimed;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * An edit racing the claim of the same entry (SC-003, 010 research R2): either the edit wins and
 * the new text is analysed, or the claim wins and the edit is refused. Never a mix.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class EditClaimRaceIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    @RepeatedTest(20)
    void theRecipeNeverMixesOldAndNewText() throws Exception {
        try (ApiClient client = newUser(port, "Racer")) {
            UUID id = submit(client, "Old title", "1 onion", RECIPE);
            client.get("/api/v1/session");
            CountDownLatch go = new CountDownLatch(1);
            Response edit;
            List<Claimed> claimed;
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<Response> editing = pool.submit(() -> {
                    go.await();
                    return PhotoTestSupport.multipart(
                            client,
                            "PUT",
                            "/api/v1/submissions/" + id,
                            Part.json(
                                    "entry",
                                    "{\"title\":\"New title\",\"ingredients\":\"2 tomatoes\","
                                            + "\"method\":\"Boil.\",\"version\":0}"));
                });
                Future<List<Claimed>> claiming = pool.submit(() -> {
                    go.await();
                    return worker.claim(10);
                });
                go.countDown();
                edit = editing.get(30, TimeUnit.SECONDS);
                claimed = claiming.get(30, TimeUnit.SECONDS);
            }
            claimed.forEach(worker::processClaimed);
            // The claim may have skipped the row while the edit held it.
            worker.runOnce();

            UUID recipe = recipeIdOf(jdbc, id);
            String name = jdbc.queryForObject("SELECT name FROM recipe WHERE id = ?", String.class, recipe);
            String ingredient = jdbc.queryForObject(
                    "SELECT name FROM recipe_ingredient WHERE recipe_id = ? AND position = 0", String.class, recipe);
            if (edit.status() == 200) {
                assertThat(List.of(name, ingredient)).containsExactly("New title", "2 tomatoes");
            } else {
                assertThat(edit.code()).isIn("SUBMISSION_LOCKED", "SUBMISSION_ALREADY_SAVED");
                assertThat(List.of(name, ingredient)).containsExactly("Old title", "1 onion");
            }
        }
    }
}
