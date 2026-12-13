package com.nikhilamin.cooknote.shared.security;

import com.nikhilamin.cooknote.account.AccountUserDetailsService;
import com.nikhilamin.cooknote.account.SecurityEventLog;
import com.nikhilamin.cooknote.account.UserAccount;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;

/**
 * Security for the JSON API (ADR-0006, research R1, R5, R10–R12): server-side sessions, SPA
 * cookie-to-header CSRF, problem-JSON 401/403, and Argon2id password hashing. Login, logout and
 * registration are JSON endpoints, so form login, HTTP basic and the default logout are off.
 *
 * <p>Roles (009 research R2): {@code /api/v1/admin/**} is for administrators; reading the own
 * account and changing its password are for both roles; everything else that needs a session is for
 * users, so a new endpoint is closed to administrators unless it is opened here.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    /** Argon2id at the OWASP minimum: 16-byte salt, 32-byte hash, parallelism 1, 19 MiB, 2 iterations. */
    static final int SALT_LENGTH = 16;

    static final int HASH_LENGTH = 32;
    static final int PARALLELISM = 1;
    static final int MEMORY_KIB = 19_456;
    static final int ITERATIONS = 2;

    @Bean
    SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http,
            CsrfTokenRepository csrfTokenRepository,
            SecurityContextRepository securityContextRepository,
            ProblemDetailAuthenticationEntryPoint authenticationEntryPoint,
            ProblemDetailAccessDeniedHandler accessDeniedHandler,
            Clock clock,
            SessionProperties sessionProperties,
            SecurityEventLog securityEventLog)
            throws Exception {
        // Created here, not as a bean, so Spring Boot does not also register it as a servlet filter.
        AbsoluteSessionTimeoutFilter absoluteTimeout =
                new AbsoluteSessionTimeoutFilter(clock, sessionProperties, securityEventLog);

        http.csrf(csrf -> csrf.spa().csrfTokenRepository(csrfTokenRepository))
                .addFilterBefore(absoluteTimeout, AnonymousAuthenticationFilter.class)
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                // A saved request would create a session for every anonymous 401.
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(
                        requests -> requests.requestMatchers(HttpMethod.GET, "/api/v1/status", "/api/v1/session")
                                .permitAll()
                                .requestMatchers(HttpMethod.POST, "/api/v1/session", "/api/v1/accounts")
                                .permitAll()
                                // Logout is idempotent: without a session it still answers 204.
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/session")
                                .permitAll()
                                // Explore and shared recipe links work without an account. Every
                                // query behind these returns public recipes only (005 research R5).
                                .requestMatchers(HttpMethod.GET, "/api/v1/public/**")
                                .permitAll()
                                // Recipe photos: the service serves a photo only to those who may see its
                                // recipe now, and answers 404 to everyone else (008 research R10).
                                .requestMatchers(HttpMethod.GET, "/api/v1/photos/**")
                                .permitAll()
                                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html", "/error")
                                .permitAll()
                                .requestMatchers("/api/v1/admin/**")
                                .hasRole(UserAccount.ROLE_ADMIN)
                                // The two things every signed-in account may do.
                                .requestMatchers(HttpMethod.GET, "/api/v1/account")
                                .authenticated()
                                .requestMatchers(HttpMethod.PUT, "/api/v1/account/password")
                                .authenticated()
                                .anyRequest()
                                .hasRole(UserAccount.ROLE_USER));
        return http.build();
    }

    /**
     * The XSRF-TOKEN cookie is readable by the SPA, which echoes it in X-XSRF-TOKEN. Photo images
     * never set it (008 research R10).
     */
    @Bean
    CsrfTokenRepository csrfTokenRepository() {
        return new ImageRequestsCsrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse());
    }

    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    /** Applied at sign-in and password change: a new session ID and a new CSRF token (FR-018). */
    @Bean
    SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository csrfTokenRepository) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(csrfTokenRepository)));
    }

    /** Stored hashes carry an {argon2} prefix so the algorithm can be upgraded later (research R5). */
    @Bean
    PasswordEncoder passwordEncoder() {
        Argon2PasswordEncoder argon2 =
                new Argon2PasswordEncoder(SALT_LENGTH, HASH_LENGTH, PARALLELISM, MEMORY_KIB, ITERATIONS);
        return new DelegatingPasswordEncoder("argon2", Map.of("argon2", argon2));
    }

    /**
     * Verifies username and password. For an unknown username the provider still hashes a dummy
     * password, so timing does not reveal whether an account exists (FR-015).
     */
    @Bean
    AuthenticationManager authenticationManager(
            AccountUserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }
}
