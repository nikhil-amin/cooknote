package com.nikhilamin.cooknote.submission.analysis;

/**
 * Which model and prompt an analyzer uses, and whose it is; known before any call.
 *
 * @param provider the Spring AI chat model ID
 */
public record AnalyzerInfo(String model, String promptVersion, String provider) {}
