package com.nikhilamin.cooknote.shared.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Registers {@link EdgeRequestFilter} when {@code cooknote.edge-secret} is set, which only the
 * {@code lambda} profile does (from {@code COOKNOTE_EDGE_SECRET}). It runs before every other
 * filter, Spring Session and Spring Security included, so they only see the cleaned request.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty("cooknote.edge-secret")
class EdgeConfig {

    static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 10;

    @Bean
    FilterRegistrationBean<EdgeRequestFilter> edgeRequestFilter(@Value("${cooknote.edge-secret}") String secret) {
        FilterRegistrationBean<EdgeRequestFilter> registration =
                new FilterRegistrationBean<>(new EdgeRequestFilter(secret));
        registration.setOrder(ORDER);
        registration.addUrlPatterns("/*");
        return registration;
    }
}
