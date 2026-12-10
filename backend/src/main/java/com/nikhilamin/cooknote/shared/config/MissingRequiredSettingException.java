package com.nikhilamin.cooknote.shared.config;

/**
 * Thrown at startup when a required setting has no value. Carries only the setting's name, never
 * any configured value.
 */
public class MissingRequiredSettingException extends RuntimeException {

    private final String settingName;

    public MissingRequiredSettingException(String settingName) {
        super("Required setting " + settingName + " is not set.");
        this.settingName = settingName;
    }

    public String getSettingName() {
        return settingName;
    }
}
