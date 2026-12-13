package com.nikhilamin.cooknote.account;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** Reports why the first administrator could not be created, without repeating any value. */
public class AdminBootstrapFailureAnalyzer extends AbstractFailureAnalyzer<AdminBootstrapException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, AdminBootstrapException cause) {
        return new FailureAnalysis(
                "The first administrator was not created. " + cause.getSettingName() + ": " + cause.getRule(),
                "Correct the value in .env, or set COOKNOTE_ADMIN_BOOTSTRAP_ENABLED=false to start without"
                        + " creating an administrator.",
                cause);
    }
}
