package com.nikhilamin.cooknote.recipe;

import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.editBody;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** SC-005: of two simultaneous edits from the same version, exactly one wins. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class RecipeEditConcurrencyIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void exactlyOneOfTwoSimultaneousEditsWins() throws Exception {
        try (User user = newUser(port, jdbc, "TwoTabs");
                ApiClient secondTab = RecipeTestSupport.anotherClient(port, jdbc, user.id());
                ExecutorService pool = Executors.newFixedThreadPool(2)) {
            user.client().get("/api/v1/session");
            secondTab.get("/api/v1/session");

            for (int run = 0; run < 20; run++) {
                UUID id = insertRecipe(jdbc, user.id(), "Start");
                String path = "/api/v1/recipes/" + id;
                CountDownLatch go = new CountDownLatch(1);
                Future<Response> first = pool.submit(() -> {
                    go.await();
                    return user.client().put(path, editBody("First", 0));
                });
                Future<Response> second = pool.submit(() -> {
                    go.await();
                    return secondTab.put(path, editBody("Second", 0));
                });
                go.countDown();
                Response a = first.get(30, TimeUnit.SECONDS);
                Response b = second.get(30, TimeUnit.SECONDS);

                assertThat(List.of(a.status(), b.status()))
                        .as("run %d: %s / %s", run, a.body(), b.body())
                        .containsExactlyInAnyOrder(200, 409);
                Response loser = a.status() == 409 ? a : b;
                assertThat(loser.code()).isEqualTo("RECIPE_VERSION_CONFLICT");
                assertThat(jdbc.queryForObject("SELECT name FROM recipe WHERE id = ?", String.class, id))
                        .isEqualTo(a.status() == 200 ? "First" : "Second");
                assertThat(jdbc.queryForObject(
                                "SELECT count(*) FROM recipe_step WHERE recipe_id = ?", Integer.class, id))
                        .isEqualTo(2);
            }
        }
    }
}
