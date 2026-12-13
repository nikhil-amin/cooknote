package com.nikhilamin.cooknote.account;

/**
 * The first administrator cannot be created from these settings, so startup stops. Carries the
 * setting's name and the broken rule, never a value.
 */
public class AdminBootstrapException extends RuntimeException {

    private final String settingName;
    private final String rule;

    public AdminBootstrapException(String settingName, String rule) {
        super(settingName + ": " + rule);
        this.settingName = settingName;
        this.rule = rule;
    }

    public String getSettingName() {
        return settingName;
    }

    public String getRule() {
        return rule;
    }
}
