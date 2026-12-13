package com.nikhilamin.cooknote.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Every admin capability refuses anonymous and {@code USER} callers (SC-001, FR-004). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class AdminAccessIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AnalysisWorker worker;

    private ApiClient owner;
    private UUID submission;
    private String ownerName;

    @BeforeEach
    void createAFailedSubmission() {
        owner = SubmissionTestSupport.newUser(port, "Private");
        ownerName = owner.get("/api/v1/account").json().path("username").asString();
        submission = AdminTestSupport.failedSubmission(owner, jdbc, worker, "provider-error");
    }

    @AfterEach
    void close() {
        owner.close();
    }

    private record Call(String method, String path) {}

    private List<Call> adminCalls() {
        return List.of(
                new Call("GET", "/api/v1/admin/dashboard"),
                new Call("GET", "/api/v1/admin/submissions?status=FAILED"),
                new Call("GET", "/api/v1/admin/submissions/" + submission),
                new Call("GET", "/api/v1/admin/submissions/" + submission + "/status"),
                new Call("POST", "/api/v1/admin/submissions/" + submission + "/retry"));
    }

    private static Response send(ApiClient client, Call call) {
        return call.method().equals("GET") ? client.get(call.path()) : client.post(call.path(), null);
    }

    private void assertRefused(ApiClient client, int status, String code) {
        for (Call call : adminCalls()) {
            Response response = send(client, call);

            assertThat(response.status()).as(call.toString()).isEqualTo(status);
            assertThat(response.code()).as(call.toString()).isEqualTo(code);
            assertThat(response.body()).doesNotContain(ownerName, "onions", "items", "totalUsers");
        }
        assertThat(SubmissionTestSupport.status(jdbc, submission)).isEqualTo("FAILED");
    }

    @Test
    void visitorsAreRefused() {
        try (ApiClient visitor = new ApiClient(port)) {
            assertRefused(visitor, 401, "NOT_AUTHENTICATED");
        }
    }

    @Test
    void usersAreRefusedEvenForTheirOwnSubmission() {
        assertRefused(owner, 403, "ACCESS_DENIED");
    }

    @Test
    void administratorsAreAllowed() {
        try (ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Allowed")) {
            for (Call call : adminCalls()) {
                assertThat(send(admin, call).status()).as(call.toString()).isBetween(200, 202);
            }
            AdminTestSupport.analyse(jdbc, worker, submission);
        }
    }

    @Test
    void aRetryWithoutTheCsrfTokenIsRefused() {
        try (ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "NoCsrf")) {
            Response response =
                    admin.sendWithoutCsrf("POST", "/api/v1/admin/submissions/" + submission + "/retry", null);

            assertThat(response.status()).isEqualTo(403);
            assertThat(response.code()).isEqualTo("CSRF_TOKEN_INVALID");
            assertThat(SubmissionTestSupport.status(jdbc, submission)).isEqualTo("FAILED");
        }
    }
}
