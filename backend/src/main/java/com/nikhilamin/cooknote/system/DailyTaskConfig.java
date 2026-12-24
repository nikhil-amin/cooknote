package com.nikhilamin.cooknote.system;

import com.nikhilamin.cooknote.account.LoginThrottle;
import com.nikhilamin.cooknote.admin.AdminRetryThrottle;
import com.nikhilamin.cooknote.photo.PhotoSweeper;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;

/** The daily task, only where requests come through the edge filter (the {@code lambda} profile). */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty("cooknote.edge-secret")
class DailyTaskConfig {

    @Bean
    DailyTasks dailyTasks(
            JdbcIndexedSessionRepository sessions,
            PhotoSweeper photoSweeper,
            LoginThrottle loginThrottle,
            AdminRetryThrottle adminRetryThrottle,
            Clock clock) {
        return new DailyTasks(sessions, photoSweeper, loginThrottle, adminRetryThrottle, clock);
    }

    /**
     * Right after the edge filter, so it sees the path without the secret. Mapped to every path
     * because the container matches mappings against the path as it arrived, secret included.
     */
    @Bean
    FilterRegistrationBean<DailyTaskFilter> dailyTaskFilter(DailyTasks tasks) {
        FilterRegistrationBean<DailyTaskFilter> registration = new FilterRegistrationBean<>(new DailyTaskFilter(tasks));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        registration.addUrlPatterns("/*");
        return registration;
    }
}
