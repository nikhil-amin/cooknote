package com.nikhilamin.cooknote.shared.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Background work of feature 003 (ADR-0007, 003 research R3): scheduling for the analysis poller
 * and recovery, and a bounded executor for analyses. Two threads and no queue: the poller claims
 * only as many submissions as can start at once, so the rest stay visibly pending and are left
 * for other instances. Pool size and poll interval are constants, not settings (Constitution II).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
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
}
