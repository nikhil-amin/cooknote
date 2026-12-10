package com.nikhilamin.cooknote.system;

import java.time.Instant;

/**
 * Body of {@code GET /api/v1/status}. The shape is identical for healthy (200) and degraded (503)
 * responses. It deliberately carries no versions, hostnames, messages or timings (FR-008).
 */
public record SystemStatusResponse(OverallStatus status, Components components, Instant checkedAt) {

    public enum OverallStatus {
        UP,
        DEGRADED
    }

    public enum ComponentStatus {
        UP,
        DOWN
    }

    /**
     * Per-component states. {@code backend} is always {@link ComponentStatus#UP}: if the backend
     * answered, it is running.
     */
    public record Components(ComponentStatus backend, ComponentStatus database) {}
}
