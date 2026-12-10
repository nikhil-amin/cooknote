package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.get;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.saveBody;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/**
 * The original text stays byte-for-byte identical through every failure mode, a retry and a save
 * (SC-003, FR-003, BR-07). Recovery is covered in AnalysisRecoveryIT.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
@TestPropertySource(properties = "cooknote.analysis.timeout=1s")
class OriginalTextImmutabilityIT {

    private static final List<String> MODES = List.of(
            "empty",
            "malformed",
            "wrong-format",
            "missing-fields",
            "partial",
            "rule-violation",
            "provider-error",
            "rate-limited",
            "timeout");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private static String text(String directive) {
        return "   Leading spaces\r\nCRLF line 🍅 marker-" + UUID.randomUUID() + "\r\n"
                + "Chop two onions. Fry them for 10 minutes.\r\n" + directive + "\r\n  ";
    }

    private byte[] stored(UUID id) {
        return SubmissionTestSupport.originalText(jdbc, id).getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void everyFailureModeKeepsTheTextIntact() {
        try (ApiClient client = newUser(port, "Keeper")) {
            for (String mode : MODES) {
                String text = text("#fake:" + mode);
                UUID id = submit(client, text);

                worker.runOnce();

                assertThat(status(jdbc, id)).as(mode).isEqualTo("FAILED");
                assertThat(stored(id)).as(mode).isEqualTo(text.getBytes(StandardCharsets.UTF_8));
                assertThat(get(client, id).json().path("originalText").asString())
                        .isEqualTo(text);
            }
        }
    }

    @Test
    void retryAndSaveKeepTheTextIntact() {
        try (ApiClient client = newUser(port, "Saver")) {
            String text = text("#fake:provider-error-once");
            UUID id = submit(client, text);
            worker.runOnce();
            assertThat(stored(id)).isEqualTo(text.getBytes(StandardCharsets.UTF_8));

            clock.advance(Duration.ofSeconds(61));
            assertThat(client.post("/api/v1/submissions/" + id + "/retry", null).status())
                    .isEqualTo(202);
            assertThat(stored(id)).isEqualTo(text.getBytes(StandardCharsets.UTF_8));
            worker.runOnce();
            assertThat(status(jdbc, id)).isEqualTo("ANALYSIS_READY");
            assertThat(stored(id)).isEqualTo(text.getBytes(StandardCharsets.UTF_8));

            assertThat(client.post("/api/v1/submissions/" + id + "/recipe", saveBody("Onions"))
                            .status())
                    .isEqualTo(201);
            assertThat(stored(id)).isEqualTo(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void aDirectUpdateOfTheTextIsRefusedByTheDatabase() {
        try (ApiClient client = newUser(port, "Tamper")) {
            String text = text("");
            UUID id = submit(client, text);

            assertThatThrownBy(() -> jdbc.update("UPDATE submission SET original_text = 'changed' WHERE id = ?", id))
                    .hasMessageContaining("submission.original_text is immutable");
            assertThat(stored(id)).isEqualTo(text.getBytes(StandardCharsets.UTF_8));
            worker.runOnce();
        }
    }
}
