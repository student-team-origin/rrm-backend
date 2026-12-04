package ro.usv.rrm.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Expeditorul folosit pentru codurile 2FA. */
@ConfigurationProperties("rrm.two-factor-mail")
public record TwoFactorMailProperties(String from) {}
