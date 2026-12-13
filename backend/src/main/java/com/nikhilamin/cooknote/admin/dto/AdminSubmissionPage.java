package com.nikhilamin.cooknote.admin.dto;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of submissions; {@code nextCursor} is null on the last page. */
public record AdminSubmissionPage(
        List<AdminSubmissionSummary> items, @Nullable String nextCursor) {}
