package com.nikhilamin.cooknote.account;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** The opt-in first administrator (ADR-0012; 009 research R13). The password is a secret. */
@ConfigurationProperties("cooknote.admin.bootstrap")
public record AdminBootstrapProperties(
        @DefaultValue("false") boolean enabled,
        @Nullable String username,
        @Nullable String password) {

    @Override
    public String toString() {
        return "AdminBootstrapProperties[enabled=" + enabled + ", username=" + username + ", password=***]";
    }
}
