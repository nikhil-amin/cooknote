package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.photo.PhotoService;
import com.nikhilamin.cooknote.recipe.RecipeContent;
import com.nikhilamin.cooknote.recipe.RecipeContentRules;
import com.nikhilamin.cooknote.recipe.RecipeService;
import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.submission.SubmissionEventLog.Event;
import com.nikhilamin.cooknote.submission.SubmissionRepository.Claimed;
import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.analysis.AnalysisRequest;
import com.nikhilamin.cooknote.submission.analysis.AnalyzerResult;
import com.nikhilamin.cooknote.submission.analysis.Draft;
import com.nikhilamin.cooknote.submission.analysis.DraftValidator;
import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import com.nikhilamin.cooknote.submission.analysis.RecipeAnalyzer;
import com.nikhilamin.cooknote.submission.analysis.Usage;
import com.nikhilamin.cooknote.submission.usage.AiLimits;
import com.nikhilamin.cooknote.submission.usage.AnalysisUsageRepository;
import com.nikhilamin.cooknote.submission.usage.CostCalculator;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs analyses (ADR-0007, research R4, R5): claim in a short transaction, analyse outside any
 * transaction on a virtual thread with the configured timeout, validate, then complete in a short
 * transaction fenced by the attempt number. Every outcome ends the {@code PROCESSING} state except
 * a crash, which {@link AnalysisRecovery} handles. Each claim also records a usage row, finished
 * with what the answer used (012 research R7). When AI analysis is not set up there is no analyzer
 * and nothing is claimed, so entries wait (014 research R2).
 */
@Component
public class AnalysisWorker implements DisposableBean {

    /** Rows claimed per round by {@link #runOnce()}. */
    static final int BATCH = 10;

    private static final Logger log = LoggerFactory.getLogger(AnalysisWorker.class);

    /** What an analyzer may report; anything else counts as a provider error. */
    private static final Set<FailureCategory> ANALYZER_CATEGORIES = Set.of(
            FailureCategory.PROVIDER_ERROR,
            FailureCategory.RATE_LIMITED,
            FailureCategory.REFUSED,
            FailureCategory.MALFORMED_OUTPUT,
            FailureCategory.UNEXPECTED_FORMAT);

    private final SubmissionRepository submissions;
    private final AnalysisAttemptRepository attempts;
    private final AnalysisUsageRepository usages;
    private final AiProperties ai;
    private final AiLimits limits;
    private final @Nullable RecipeAnalyzer analyzer;
    private final SubmissionProperties properties;
    private final SubmissionEventLog events;
    private final RecipeService recipeService;
    private final PhotoService photoService;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final ExecutorService analysisCalls = Executors.newVirtualThreadPerTaskExecutor();

    public AnalysisWorker(
            SubmissionRepository submissions,
            AnalysisAttemptRepository attempts,
            AnalysisUsageRepository usages,
            // Before the analyzer, so a wrong COOKNOTE_ANALYZER is reported by name at startup.
            AiProperties ai,
            AiLimits limits,
            ObjectProvider<RecipeAnalyzer> analyzer,
            SubmissionProperties properties,
            SubmissionEventLog events,
            RecipeService recipeService,
            PhotoService photoService,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.submissions = submissions;
        this.attempts = attempts;
        this.usages = usages;
        this.ai = ai;
        this.limits = limits;
        this.analyzer = analyzer.getIfAvailable();
        this.properties = properties;
        this.events = events;
        this.recipeService = recipeService;
        this.photoService = photoService;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /**
     * Claims and analyses pending submissions in the calling thread until none is left. Used by
     * tests, which run with the poller disabled (research R3).
     *
     * @return the number of submissions processed
     */
    public int runOnce() {
        int processed = 0;
        List<Claimed> claimed;
        do {
            claimed = claim(BATCH);
            claimed.forEach(this::processClaimed);
            processed += claimed.size();
        } while (!claimed.isEmpty());
        return processed;
    }

    /**
     * Claims up to {@code limit} pending submissions and records their attempts, in one
     * transaction. An attempt the budget or the owner's daily limit stops is finished here, without
     * any call, and comes back marked as blocked (012 research R8).
     */
    public List<Claimed> claim(int limit) {
        if (analyzer == null) {
            return List.of();
        }
        var info = analyzer.info();
        List<Claimed> claimed = transaction.execute(status -> {
            var now = clock.instant();
            List<Claimed> rows = submissions.claim(limit, now, properties.lease());
            if (rows.isEmpty()) {
                return rows;
            }
            boolean paused = limits.budgetState().reached();
            List<Claimed> decided = new ArrayList<>(rows.size());
            for (Claimed row : rows) {
                attempts.insertInProgress(row.id(), row.attemptNo(), row.trigger(), row.triggeredBy(), now);
                FailureCategory blocked = blockedBy(row, paused);
                if (blocked == null) {
                    // Inserted now, so the next row of the same owner already counts it.
                    usages.insertAtClaim(
                            row.ownerId(),
                            row.id(),
                            row.attemptNo(),
                            row.trigger(),
                            info,
                            ai.inputPricePerMtok(),
                            ai.outputPricePerMtok(),
                            now);
                    decided.add(row);
                } else {
                    completeBlocked(row, blocked, now);
                    decided.add(row.blockedBy(blocked));
                }
            }
            return decided;
        });
        List<Claimed> result = claimed == null ? List.of() : claimed;
        for (Claimed row : result) {
            Event event = row.blocked() == null
                    ? Event.ANALYSIS_STARTED
                    : row.blocked() == FailureCategory.BUDGET_REACHED
                            ? Event.ANALYSIS_BLOCKED_BUDGET
                            : Event.ANALYSIS_BLOCKED_DAILY_LIMIT;
            events.record(event, row.id(), row.ownerId(), row.attemptNo(), row.blocked());
        }
        return result;
    }

    /** The limit that stops this attempt, if any. Only attempts the owner started count daily. */
    private @Nullable FailureCategory blockedBy(Claimed row, boolean paused) {
        if (paused) {
            return FailureCategory.BUDGET_REACHED;
        }
        boolean ownerStarted =
                row.trigger() == AttemptTrigger.SUBMISSION || row.trigger() == AttemptTrigger.OWNER_RETRY;
        return ownerStarted && limits.dailyState(row.ownerId()).reached() ? FailureCategory.DAILY_LIMIT_REACHED : null;
    }

    private void completeBlocked(Claimed row, FailureCategory category, Instant now) {
        submissions.completeBlocked(
                row.id(),
                row.attemptNo(),
                category,
                row.trigger() == AttemptTrigger.OWNER_RETRY,
                now.minus(properties.retryCooldown()),
                now);
        String detail = category == FailureCategory.BUDGET_REACHED ? "monthly budget reached" : "daily limit reached";
        attempts.finish(row.id(), row.attemptNo(), AttemptOutcome.FAILED, category, detail, now);
    }

    /** Analyses one claimed submission and stores the outcome. Never throws. */
    public void processClaimed(Claimed claimed) {
        if (claimed.blocked() != null) {
            return;
        }
        @Nullable Usage used = null;
        try {
            AnalyzerResult result = callAnalyzer(claimed);
            switch (result) {
                case AnalyzerResult.ProviderFailure(FailureCategory category, String detail, Usage usage) -> {
                    used = usage;
                    completeFailed(claimed, category, detail, usage);
                }
                case AnalyzerResult.RawOutput(String body, Usage usage) -> {
                    used = usage;
                    switch (DraftValidator.validate(body)) {
                        case DraftValidator.Result.Valid(var draft) -> completeSaved(claimed, draft, usage);
                        case DraftValidator.Result.Invalid(FailureCategory category, String detail) ->
                            completeFailed(claimed, category, detail, usage);
                    }
                }
            }
        } catch (RuntimeException ex) {
            // Our own code failed after (or around) the analyzer call (research R5).
            log.error("Unexpected error while completing an analysis [submissionId={}]", claimed.id(), ex);
            try {
                completeFailed(
                        claimed,
                        FailureCategory.UNEXPECTED_ERROR,
                        "unexpected error: " + ex.getClass().getSimpleName(),
                        used);
            } catch (RuntimeException again) {
                log.error("Could not record the failure [submissionId={}]; recovery will", claimed.id(), again);
            }
        }
    }

    /** The analyzer call, outside any transaction, bounded by the analysis timeout. */
    private AnalyzerResult callAnalyzer(Claimed claimed) {
        AnalysisRequest request =
                new AnalysisRequest(claimed.title(), claimed.ingredients(), claimed.method(), claimed.attemptNo());
        RecipeAnalyzer configured = configuredAnalyzer();
        Future<AnalyzerResult> call = analysisCalls.submit(() -> configured.analyze(request));
        try {
            AnalyzerResult result = call.get(properties.timeout().toMillis(), TimeUnit.MILLISECONDS);
            if (result == null) {
                return new AnalyzerResult.RawOutput(null, null);
            }
            if (result instanceof AnalyzerResult.ProviderFailure failure
                    && !ANALYZER_CATEGORIES.contains(failure.category())) {
                return new AnalyzerResult.ProviderFailure(
                        FailureCategory.PROVIDER_ERROR, "unexpected provider category", failure.usage());
            }
            return result;
        } catch (TimeoutException ex) {
            call.cancel(true);
            return new AnalyzerResult.ProviderFailure(
                    FailureCategory.TIMEOUT,
                    "no answer within " + properties.timeout().toSeconds() + "s",
                    estimate(claimed));
        } catch (ExecutionException ex) {
            return new AnalyzerResult.ProviderFailure(
                    FailureCategory.PROVIDER_ERROR,
                    "analyzer threw " + ex.getCause().getClass().getSimpleName(),
                    null);
        } catch (InterruptedException ex) {
            call.cancel(true);
            Thread.currentThread().interrupt();
            return new AnalyzerResult.ProviderFailure(FailureCategory.TIMEOUT, "worker interrupted", estimate(claimed));
        }
    }

    /** What a call that never answered may have cost (research R6). */
    private Usage estimate(Claimed claimed) {
        var info = configuredAnalyzer().info();
        int characters = characters(claimed.title()) + characters(claimed.ingredients()) + characters(claimed.method());
        return new Usage(
                info.model(),
                info.promptVersion(),
                CostCalculator.estimatedInputTokens(characters),
                ai.maxOutputTokens(),
                true);
    }

    /** Only reached for a claimed row, and nothing is claimed without an analyzer. */
    private RecipeAnalyzer configuredAnalyzer() {
        return Objects.requireNonNull(analyzer, "no analyzer is configured");
    }

    private static int characters(@Nullable String text) {
        return text == null ? 0 : text.codePointCount(0, text.length());
    }

    /**
     * Saves a valid result as a private recipe at once (research R3, Constitution V): one
     * transaction, fenced by the attempt number, moves the entry to SAVED, creates the recipe under
     * the reserved ID and moves its photo. A result that does not make a saveable recipe fails.
     */
    private void completeSaved(Claimed claimed, Draft draft, @Nullable Usage usage) {
        RecipeContent content = RecipeContentRules.normalise(named(draft.toRecipeContent(), claimed.title()));
        List<FieldError> problems = RecipeContentRules.validate(content, RecipeContentRules.Mode.SAVE);
        if (!problems.isEmpty()) {
            completeFailed(
                    claimed,
                    FailureCategory.RULE_VIOLATION,
                    problems.stream()
                            .map(error -> error.field() + ": " + error.code())
                            .collect(Collectors.joining("; ")),
                    usage);
            return;
        }
        boolean current = Boolean.TRUE.equals(transaction.execute(status -> {
            var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
            // Recorded even for a discarded result: the call was made.
            usages.finish(claimed.id(), claimed.attemptNo(), usage, now);
            if (submissions.completeSaved(claimed.id(), claimed.attemptNo(), now) == 0) {
                return false;
            }
            recipeService.createFromAnalysis(claimed.ownerId(), claimed.id(), claimed.plannedRecipeId(), content, now);
            photoService.promoteSubmissionPhoto(claimed.id(), claimed.plannedRecipeId());
            attempts.finish(claimed.id(), claimed.attemptNo(), AttemptOutcome.SUCCEEDED, null, null, now);
            return true;
        }));
        events.record(
                current ? Event.ANALYSIS_SUCCEEDED : Event.STALE_RESULT_DISCARDED,
                claimed.id(),
                claimed.ownerId(),
                claimed.attemptNo(),
                null);
        if (current) {
            events.record(Event.RECIPE_CREATED, claimed.id(), claimed.ownerId(), claimed.attemptNo(), null);
        }
    }

    /** The owner's title is the recipe name; only entries without one keep the analyzer's. */
    private static RecipeContent named(RecipeContent content, @Nullable String title) {
        return title == null
                ? content
                : new RecipeContent(
                        title,
                        content.classification(),
                        content.ingredients(),
                        content.steps(),
                        content.prepMinutes(),
                        content.cookMinutes(),
                        content.servings());
    }

    private void completeFailed(
            Claimed claimed, FailureCategory category, @Nullable String detail, @Nullable Usage usage) {
        boolean current = Boolean.TRUE.equals(transaction.execute(status -> {
            var now = clock.instant();
            usages.finish(claimed.id(), claimed.attemptNo(), usage, now);
            if (submissions.completeFailed(claimed.id(), claimed.attemptNo(), category, now) == 0) {
                return false;
            }
            attempts.finish(claimed.id(), claimed.attemptNo(), AttemptOutcome.FAILED, category, truncate(detail), now);
            return true;
        }));
        events.record(
                current ? Event.ANALYSIS_FAILED : Event.STALE_RESULT_DISCARDED,
                claimed.id(),
                claimed.ownerId(),
                claimed.attemptNo(),
                category);
    }

    private static @Nullable String truncate(@Nullable String detail) {
        return detail == null || detail.length() <= 1000 ? detail : detail.substring(0, 999) + "…";
    }

    @Override
    public void destroy() {
        analysisCalls.shutdownNow();
    }
}
