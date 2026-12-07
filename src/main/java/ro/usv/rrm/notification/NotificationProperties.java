package ro.usv.rrm.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Expeditorul folosit de mesajele despre rezervări. */
@ConfigurationProperties("rrm.notifications")
public record NotificationProperties(String mailFrom) {}
