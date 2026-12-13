package com.nikhilamin.cooknote.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nikhilamin.cooknote.account.AccountErrors.LoginThrottledException;
import com.nikhilamin.cooknote.account.AccountErrors.UsernameUnavailableException;
import com.nikhilamin.cooknote.account.AccountErrors.ValidationFailedException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Exception-handler slice only; the security filter chain is covered by SecurityFilterChainIT.
@WebMvcTest(controllers = ApiErrorsTest.ThrowingController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(ApiErrorsTest.ThrowingController.class)
class ApiErrorsTest {

    private static final String INTERNAL_MESSAGE = "secret internal failure: SELECT * FROM users";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void unknownApiPathReturns404ProblemDetails() throws Exception {
        mockMvc.perform(get("/api/v1/nope"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().json("""
                                {
                                  "type": "about:blank",
                                  "title": "Not Found",
                                  "status": 404,
                                  "detail": "No resource exists at this path.",
                                  "instance": "/api/v1/nope"
                                }
                                """, JsonCompareMode.STRICT));
    }

    /** 008 research R13: an upload over the multipart limit is the photo size error. */
    @Test
    void anUploadOverTheLimitIsPhotoTooLarge() throws Exception {
        mockMvc.perform(get("/api/v1/test-only/too-large"))
                .andExpect(status().is(413))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().json("""
                                {
                                  "type": "about:blank",
                                  "title": "Content Too Large",
                                  "status": 413,
                                  "detail": "This photo is larger than 5 MB. Choose a smaller photo.",
                                  "instance": "/api/v1/test-only/too-large",
                                  "code": "PHOTO_TOO_LARGE"
                                }
                                """, JsonCompareMode.STRICT));
    }

    @Test
    void unexpectedFailureReturnsGeneric500WithCorrelationId() throws Exception {
        String body = mockMvc.perform(get("/api/v1/test-only/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Internal Server Error"))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.detail").value("An unexpected error occurred. Please try again later."))
                .andExpect(jsonPath("$.instance").value("/api/v1/test-only/boom"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode json = JsonMapper.builder().build().readTree(body);
        String correlationId = json.path("correlationId").asString();
        assertThat(UUID.fromString(correlationId).toString()).isEqualTo(correlationId);

        assertThat(body)
                .doesNotContain(INTERNAL_MESSAGE)
                .doesNotContain("RuntimeException")
                .doesNotContain("java.lang")
                .doesNotContain("at com.");
    }

    @Test
    void validationFailedListsEveryFieldError() throws Exception {
        mockMvc.perform(get("/api/v1/test-only/validation"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().json("""
                                {
                                  "type": "about:blank",
                                  "title": "Bad Request",
                                  "status": 400,
                                  "detail": "Some fields need attention.",
                                  "instance": "/api/v1/test-only/validation",
                                  "code": "VALIDATION_FAILED",
                                  "errors": [
                                    { "field": "username", "code": "USERNAME_INVALID", "message": "Use 3 to 30 letters." },
                                    { "field": "password", "code": "PASSWORD_TOO_SHORT", "message": "Use at least 8." }
                                  ]
                                }
                                """, JsonCompareMode.STRICT));
    }

    @Test
    void missingRequiredJsonFieldIsReportedAsRequired() throws Exception {
        mockMvc.perform(post("/api/v1/test-only/required")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"other\":\"present\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.detail").value("Some fields need attention."))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"))
                .andExpect(jsonPath("$.errors[0].message").value("This field is required."));
    }

    @Test
    void blankFieldIsReportedAsRequired() throws Exception {
        mockMvc.perform(post("/api/v1/test-only/required")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \",\"other\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2))
                .andExpect(jsonPath("$.errors[*].code")
                        .value(org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.equalTo("REQUIRED"))));
    }

    @Test
    void malformedJsonKeepsTheFrameworkBadRequest() throws Exception {
        mockMvc.perform(post("/api/v1/test-only/required")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").doesNotExist())
                .andExpect(jsonPath("$.instance").value("/api/v1/test-only/required"));
    }

    @Test
    void usernameUnavailableIs409WithField() throws Exception {
        mockMvc.perform(get("/api/v1/test-only/unavailable"))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().json("""
                                {
                                  "type": "about:blank",
                                  "title": "Conflict",
                                  "status": 409,
                                  "detail": "This username is not available.",
                                  "instance": "/api/v1/test-only/unavailable",
                                  "code": "USERNAME_UNAVAILABLE",
                                  "field": "username"
                                }
                                """, JsonCompareMode.STRICT));
    }

    @Test
    void loginThrottledHasRetryAfter() throws Exception {
        mockMvc.perform(get("/api/v1/test-only/throttled"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "600"))
                .andExpect(jsonPath("$.code").value("LOGIN_THROTTLED"))
                .andExpect(jsonPath("$.retryAfterSeconds").value(600))
                .andExpect(jsonPath("$.detail").value("Too many attempts. Try again in 10 minutes."));
    }

    record RequiredFields(@NotBlank String name, @NotBlank String other) {}

    /** Test-only endpoints that fail in the ways the handler must map. */
    @RestController
    static class ThrowingController {

        @GetMapping("/api/v1/test-only/boom")
        String boom() {
            throw new RuntimeException(INTERNAL_MESSAGE);
        }

        @GetMapping("/api/v1/test-only/validation")
        String validation() {
            throw new ValidationFailedException(List.of(
                    new FieldError("username", "USERNAME_INVALID", "Use 3 to 30 letters."),
                    new FieldError("password", "PASSWORD_TOO_SHORT", "Use at least 8.")));
        }

        @PostMapping("/api/v1/test-only/required")
        String required(@Valid @RequestBody RequiredFields body) {
            return body.name();
        }

        @GetMapping("/api/v1/test-only/unavailable")
        String unavailable() {
            throw new UsernameUnavailableException();
        }

        @GetMapping("/api/v1/test-only/throttled")
        String throttled() {
            throw new LoginThrottledException(600);
        }

        @GetMapping("/api/v1/test-only/too-large")
        String tooLarge() {
            throw new MaxUploadSizeExceededException(5L * 1024 * 1024);
        }
    }
}
