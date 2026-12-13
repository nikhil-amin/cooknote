package com.nikhilamin.cooknote.admin;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Admin area settings (contracts/configuration.md).
 *
 * @param retryLimitPerMinute analysis retries one administrator may request per minute (FR-016)
 */
@ConfigurationProperties("cooknote.admin")
public record AdminProperties(@DefaultValue("30") int retryLimitPerMinute) {

    static final String RETRY_LIMIT_SETTING = "COOKNOTE_ADMIN_RETRY_LIMIT_PER_MINUTE";

    public AdminProperties {
        if (retryLimitPerMinute < 1) {
            throw new IllegalArgumentException(RETRY_LIMIT_SETTING + " must be 1 or more.");
        }
    }
}
