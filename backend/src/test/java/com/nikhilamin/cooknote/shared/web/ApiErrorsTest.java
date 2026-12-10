package com.nikhilamin.cooknote.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest(controllers = ApiErrorsTest.ThrowingController.class)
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
                .andExpect(content()
                        .json(
                                """
                                {
                                  "type": "about:blank",
                                  "title": "Not Found",
                                  "status": 404,
                                  "detail": "No resource exists at this path.",
                                  "instance": "/api/v1/nope"
                                }
                                """,
                                JsonCompareMode.STRICT));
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

    /** Test-only endpoint that fails with an internal message that must never reach the client. */
    @RestController
    static class ThrowingController {

        @GetMapping("/api/v1/test-only/boom")
        String boom() {
            throw new RuntimeException(INTERNAL_MESSAGE);
        }
    }
}
