package com.nikhilamin.cooknote.system;

import com.nikhilamin.cooknote.system.SystemStatusResponse.OverallStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/status")
@Tag(name = "System", description = "Application health")
public class StatusController {

    private final StatusService statusService;

    public StatusController(StatusService statusService) {
        this.statusService = statusService;
    }

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            summary = "Report backend and database status",
            description = "Public. The body has the same shape for 200 and 503.")
    @ApiResponse(
            responseCode = "200",
            description = "All components are up",
            content = @Content(schema = @Schema(implementation = SystemStatusResponse.class)))
    @ApiResponse(
            responseCode = "503",
            description = "At least one component is down",
            content = @Content(schema = @Schema(implementation = SystemStatusResponse.class)))
    public ResponseEntity<SystemStatusResponse> status() {
        SystemStatusResponse body = statusService.currentStatus();
        HttpStatus httpStatus = body.status() == OverallStatus.UP ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE;
        return ResponseEntity.status(httpStatus)
                .cacheControl(CacheControl.noStore())
                .body(body);
    }
}
