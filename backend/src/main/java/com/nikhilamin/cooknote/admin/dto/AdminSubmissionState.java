package com.nikhilamin.cooknote.admin.dto;

import com.nikhilamin.cooknote.submission.SubmissionStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * Where an unfinished submission stands, for the details page to poll (contracts/admin-api.md). It
 * carries no text, owner or attempt detail, so reading it is not audited; the page asks for the
 * audited details again only when this changes (FR-018, SC-004).
 */
public record AdminSubmissionState(UUID id, SubmissionStatus status, Instant statusChangedAt) {}
