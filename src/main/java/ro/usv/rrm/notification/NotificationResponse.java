package ro.usv.rrm.notification;

import java.time.OffsetDateTime;

/** Notificarea afișată în panoul utilizatorului. */
public record NotificationResponse(
    long id,
    String tip,
    String mesaj,
    boolean citita,
    Long rezervareId,
    OffsetDateTime dataCreare) {}
