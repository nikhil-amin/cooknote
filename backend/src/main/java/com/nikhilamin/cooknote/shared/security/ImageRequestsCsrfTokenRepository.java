package com.nikhilamin.cooknote.shared.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * The XSRF-TOKEN cookie repository, except that photo images never set the cookie (008
 * contracts/photos-api.md: no {@code Set-Cookie} on an image response, research R10). The SPA
 * handler loads a token on every request, which would issue a new cookie to an image request that
 * arrives without one. Image requests are GETs, which CSRF protection never checks, so not saving the
 * token changes nothing else; the SPA still gets its cookie from {@code GET /api/v1/session}.
 */
final class ImageRequestsCsrfTokenRepository implements CsrfTokenRepository {

    private static final RequestMatcher PHOTO_IMAGES =
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/api/v1/photos/**");

    private final CsrfTokenRepository delegate;

    ImageRequestsCsrfTokenRepository(CsrfTokenRepository delegate) {
        this.delegate = delegate;
    }

    @Override
    public CsrfToken generateToken(HttpServletRequest request) {
        return delegate.generateToken(request);
    }

    @Override
    public void saveToken(@Nullable CsrfToken token, HttpServletRequest request, HttpServletResponse response) {
        if (!PHOTO_IMAGES.matches(request)) {
            delegate.saveToken(token, request, response);
        }
    }

    @Override
    public @Nullable CsrfToken loadToken(HttpServletRequest request) {
        return delegate.loadToken(request);
    }
}
