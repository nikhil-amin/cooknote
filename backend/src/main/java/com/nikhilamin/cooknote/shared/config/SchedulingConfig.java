package com.nikhilamin.cooknote.shared.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Background work: scheduling for the analysis poller
 * and recovery, and a bounded executor for analyses. Two threads and no queue: the poller claims
 * only as many submissions as can start at once, so the rest stay visibly pending and are left
 * for other instances. Pool size and poll interval are constants, not settings.
 *
 * <p>{@code cooknote.scheduling.enabled=false} (the {@code lambda} profile) switches every timer off:
 * on AWS Lambda the app is frozen between requests, so timers would fire at random moments and keep
 * the database awake. The daily task ({@code system.DailyTasks}) does their clean-up there instead.
 */
@Configuration(proxyBeanMethods = false)
public class SchedulingConfig {

    public static final int ANALYSIS_THREADS = 2;

    @Bean
    ThreadPoolTaskExecutor analysisExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(ANALYSIS_THREADS);
        executor.setMaxPoolSize(ANALYSIS_THREADS);
        executor.setQueueCapacity(0);
        executor.setThreadNamePrefix("analysis-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        return executor;
    }

    /** The timers: on unless {@code cooknote.scheduling.enabled} is false. */
    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    @ConditionalOnBooleanProperty(name = "cooknote.scheduling.enabled", matchIfMissing = true)
    static class Timers {}
}
