package com.nikhilamin.cooknote.shared.config;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.util.StringUtils;

/**
 * Stops startup when a required setting is missing or blank (FR-013). Runs after config data
 * (including the imported root {@code .env}) has been loaded, so every source is visible.
 */
public class RequiredSettingsCheck implements EnvironmentPostProcessor, Ordered {

    static final String DATABASE_PASSWORD_PROPERTY = "cooknote.database.password";
    static final String DATABASE_PASSWORD_SETTING = "COOKNOTE_DB_PASSWORD";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!StringUtils.hasText(environment.getProperty(DATABASE_PASSWORD_PROPERTY))) {
            throw new MissingRequiredSettingException(DATABASE_PASSWORD_SETTING);
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
