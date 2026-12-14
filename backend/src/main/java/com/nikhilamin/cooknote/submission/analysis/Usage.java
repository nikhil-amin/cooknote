package com.nikhilamin.cooknote.submission.analysis;

/**
 * What one answer used (012 contracts/analyzer-contract.md). Numbers and names only, never text.
 *
 * @param estimated true when the provider gave no figures and the worker worked them out
 */
public record Usage(String model, String promptVersion, int inputTokens, int outputTokens, boolean estimated) {}
