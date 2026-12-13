package com.nikhilamin.cooknote.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.photo.PhotoStorageProperties;
import com.nikhilamin.cooknote.photo.PhotoTestSupport;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * An administrator account is for administration only, and the admin area is for administrators
 * only (FR-004, FR-007; contracts/admin-api.md "Access rules").
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class AdminRoleBoundaryIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PhotoStorageProperties storage;

    private record Call(String method, String path) {}

    private static List<Call> userOnlyCalls() {
        String id = UUID.randomUUID().toString();
        return List.of(
                new Call("POST", "/api/v1/submissions"),
                new Call("GET", "/api/v1/submissions"),
                new Call("GET", "/api/v1/submissions/" + id),
                new Call("POST", "/api/v1/submissions/" + id + "/retry"),
                new Call("PUT", "/api/v1/submissions/" + id),
                new Call("DELETE", "/api/v1/submissions/" + id),
                new Call("GET", "/api/v1/recipes"),
                new Call("GET", "/api/v1/recipes/" + id),
                new Call("PUT", "/api/v1/recipes/" + id),
                new Call("DELETE", "/api/v1/recipes/" + id),
                new Call("PUT", "/api/v1/recipes/" + id + "/visibility"),
                new Call("PUT", "/api/v1/recipes/" + id + "/photo"),
                new Call("DELETE", "/api/v1/recipes/" + id + "/photo"),
                new Call("GET", "/api/v1/bookmarks"),
                new Call("GET", "/api/v1/bookmarks/" + id),
                new Call("PUT", "/api/v1/bookmarks/" + id),
                new Call("DELETE", "/api/v1/bookmarks/" + id),
                new Call("PUT", "/api/v1/account/username"),
                new Call("GET", "/api/v1/account/username-availability?username=someone"),
                new Call("POST", "/api/v1/account/deletion"));
    }

    private static Response send(ApiClient client, Call call) {
        return switch (call.method()) {
            case "GET" -> client.get(call.path());
            case "POST" -> client.post(call.path(), "{}");
            case "PUT" -> client.put(call.path(), "{}");
            case "DELETE" -> client.delete(call.path());
            default -> throw new IllegalArgumentException(call.method());
        };
    }

    @Test
    void anAdministratorIsRefusedEveryUserEndpoint() {
        try (ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Boundary")) {
            for (Call call : userOnlyCalls()) {
                Response response = send(admin, call);

                assertThat(response.status()).as(call.toString()).isEqualTo(403);
                assertThat(response.code()).as(call.toString()).isEqualTo("ACCESS_DENIED");
            }
        }
    }

    @Test
    void anAdministratorKeepsTheSessionAccountAndPublicEndpoints() {
        try (ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Visitor");
                RecipeTestSupport.User cook = RecipeTestSupport.newUser(port, jdbc, "Public")) {
            UUID recipe = RecipeTestSupport.insertPublicRecipe(jdbc, cook.id(), "Open dal", "VEG", Instant.now());
            UUID publicPhoto = PhotoTestSupport.insertPhoto(jdbc, storage, cook.id(), recipe);
            UUID hidden = RecipeTestSupport.insertRecipe(jdbc, cook.id(), "Secret dal");
            UUID privatePhoto = PhotoTestSupport.insertPhoto(jdbc, storage, cook.id(), hidden);

            assertThat(admin.get("/api/v1/session").status()).isEqualTo(200);
            assertThat(admin.get("/api/v1/account").status()).isEqualTo(200);
            assertThat(admin.get("/api/v1/public/recipes").status()).isEqualTo(200);
            assertThat(admin.get("/api/v1/public/recipes/" + recipe).status()).isEqualTo(200);
            assertThat(PhotoTestSupport.fetch(port, "/api/v1/photos/" + publicPhoto + "/display", admin)
                            .status())
                    .isEqualTo(200);
            assertThat(PhotoTestSupport.fetch(port, "/api/v1/photos/" + privatePhoto + "/display", admin)
                            .status())
                    .isEqualTo(404);
        }
    }

    @Test
    void usersAndVisitorsAreRefusedTheAdminArea() {
        try (ApiClient user = SubmissionTestSupport.newUser(port, "Curious");
                ApiClient visitor = new ApiClient(port)) {
            Response asUser = user.get("/api/v1/admin/anything");
            assertThat(asUser.status()).isEqualTo(403);
            assertThat(asUser.code()).isEqualTo("ACCESS_DENIED");

            Response asVisitor = visitor.get("/api/v1/admin/anything");
            assertThat(asVisitor.status()).isEqualTo(401);
            assertThat(asVisitor.code()).isEqualTo("NOT_AUTHENTICATED");
        }
    }
}
