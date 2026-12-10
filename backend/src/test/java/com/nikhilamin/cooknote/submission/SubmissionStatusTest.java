package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionStatus.ANALYSIS_READY;
import static com.nikhilamin.cooknote.submission.SubmissionStatus.FAILED;
import static com.nikhilamin.cooknote.submission.SubmissionStatus.PENDING_ANALYSIS;
import static com.nikhilamin.cooknote.submission.SubmissionStatus.PROCESSING;
import static com.nikhilamin.cooknote.submission.SubmissionStatus.SAVED;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** FR-005, data-model.md "State transitions". */
class SubmissionStatusTest {

    private static final Map<SubmissionStatus, Set<SubmissionStatus>> ALLOWED = Map.of(
            PENDING_ANALYSIS, EnumSet.of(PROCESSING),
            PROCESSING, EnumSet.of(ANALYSIS_READY, FAILED, PENDING_ANALYSIS),
            FAILED, EnumSet.of(PENDING_ANALYSIS),
            ANALYSIS_READY, EnumSet.of(SAVED),
            SAVED, EnumSet.noneOf(SubmissionStatus.class));

    @Test
    void allowsExactlyTheDocumentedTransitions() {
        for (SubmissionStatus from : SubmissionStatus.values()) {
            for (SubmissionStatus to : SubmissionStatus.values()) {
                assertThat(from.canTransitionTo(to))
                        .as("%s -> %s", from, to)
                        .isEqualTo(ALLOWED.get(from).contains(to));
            }
        }
    }

    @Test
    void savedIsFinal() {
        for (SubmissionStatus to : SubmissionStatus.values()) {
            assertThat(SAVED.canTransitionTo(to)).isFalse();
        }
        assertThat(SAVED.isOpen()).isFalse();
        assertThat(FAILED.isOpen()).isTrue();
    }
}
