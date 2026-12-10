package com.nikhilamin.cooknote.system;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nikhilamin.cooknote.system.SystemStatusResponse.Components;
import com.nikhilamin.cooknote.system.SystemStatusResponse.ComponentStatus;
import com.nikhilamin.cooknote.system.SystemStatusResponse.OverallStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(StatusController.class)
class StatusControllerTest {

    private static final Instant CHECKED_AT = Instant.parse("2026-12-09T10:15:30Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StatusService statusService;

    @Test
    void healthyReturns200WithContractBody() throws Exception {
        when(statusService.currentStatus())
                .thenReturn(new SystemStatusResponse(
                        OverallStatus.UP, new Components(ComponentStatus.UP, ComponentStatus.UP), CHECKED_AT));

        mockMvc.perform(get("/api/v1/status"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content()
                        .json(
                                """
                                {
                                  "status": "UP",
                                  "components": { "backend": "UP", "database": "UP" },
                                  "checkedAt": "2026-12-09T10:15:30Z"
                                }
                                """,
                                JsonCompareMode.STRICT));
    }

    @Test
    void degradedReturns503WithSameShape() throws Exception {
        when(statusService.currentStatus())
                .thenReturn(new SystemStatusResponse(
                        OverallStatus.DEGRADED,
                        new Components(ComponentStatus.UP, ComponentStatus.DOWN),
                        CHECKED_AT));

        mockMvc.perform(get("/api/v1/status"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content()
                        .json(
                                """
                                {
                                  "status": "DEGRADED",
                                  "components": { "backend": "UP", "database": "DOWN" },
                                  "checkedAt": "2026-12-09T10:15:30Z"
                                }
                                """,
                                JsonCompareMode.STRICT));
    }
}
