package com.nikhilamin.cooknote.shared.config;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** Reports a missing required setting by name and tells the developer how to provide it. */
public class MissingRequiredSettingFailureAnalyzer extends AbstractFailureAnalyzer<MissingRequiredSettingException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, MissingRequiredSettingException cause) {
        return new FailureAnalysis(
                "Required setting " + cause.getSettingName() + " is not set.",
                "Copy .env.example to .env and set a value.",
                cause);
    }
}
