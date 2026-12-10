package ro.usv.rrm.notification;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Persistența notificărilor și selecția rezervărilor eligibile pentru memento. */
@Repository
@RequiredArgsConstructor
class NotificationRepository {

  private final JdbcClient jdbc;

  List<NotificationResponse> find(long userId, boolean unreadOnly) {
    return jdbc.sql(
            """
            SELECT id, tip, mesaj, citita, rezervare_id, data_creare
            FROM notificare
            WHERE utilizator_id = :userId AND (NOT :unreadOnly OR NOT citita)
            ORDER BY data_creare DESC, id DESC
            """)
        .param("userId", userId)
        .param("unreadOnly", unreadOnly)
        .query((row, index) ->
            new NotificationResponse(
                row.getLong("id"),
                row.getString("tip"),
                row.getString("mesaj"),
                row.getBoolean("citita"),
                row.getObject("rezervare_id", Long.class),
                row.getObject("data_creare", OffsetDateTime.class)))
        .list();
  }

  boolean markAsRead(long userId, long id) {
    return jdbc.sql(
                "UPDATE notificare SET citita = TRUE WHERE utilizator_id = :userId AND id = :id")
            .param("userId", userId)
            .param("id", id)
            .update()
        == 1;
  }

  void markAllAsRead(long userId) {
    jdbc.sql("UPDATE notificare SET citita = TRUE WHERE utilizator_id = :userId AND NOT citita")
        .param("userId", userId)
        .update();
  }

  void insert(long userId, long reservationId, String message) {
    insert(userId, reservationId, "SchimbareStare", message);
  }

  /** {@code type} este una din valorile permise de CHECK-ul coloanei {@code tip}. */
  void insert(long userId, long reservationId, String type, String message) {
    jdbc.sql(
            """
            INSERT INTO notificare (utilizator_id, rezervare_id, tip, mesaj)
            VALUES (:userId, :reservationId, :type, :message)
            """)
        .param("userId", userId)
        .param("reservationId", reservationId)
        .param("type", type)
        .param("message", message)
        .update();
  }

  List<Long> pastApprovers(long reservationId) {
    return jdbc.sql("SELECT DISTINCT aprobator_id FROM aprobare WHERE rezervare_id = :id")
        .param("id", reservationId)
        .query(Long.class)
        .list();
  }

  long coordinator(long grantId) {
    return jdbc.sql("SELECT coordonator_id FROM grant_cercetare WHERE id = :id")
        .param("id", grantId)
        .query(Long.class)
        .single();
  }

  List<NotificationMail> insertReminders(
      OffsetDateTime now, int minutes, int lowerBound, String label) {
    return jdbc.sql(
            """
            WITH due AS (
              SELECT r.id, r.solicitant_id, resource.denumire
              FROM rezervare r JOIN resursa resource ON resource.id = r.resursa_id
              WHERE r.stare = 'Aprobata'
                AND r.start > :now + make_interval(mins => :lowerBound)
                AND r.start <= :now + make_interval(mins => :minutes)
                AND NOT EXISTS (
                  SELECT 1 FROM notificare n
                  WHERE n.rezervare_id = r.id AND n.memento_minute = :minutes
                )
              ORDER BY r.start
              LIMIT 100
              FOR UPDATE OF r SKIP LOCKED
            )
            INSERT INTO notificare (utilizator_id, rezervare_id, tip, mesaj, memento_minute)
            SELECT solicitant_id, id, 'Memento',
                   format('Rezervarea #%s pentru %s începe în mai puțin de %s.', id, denumire, :label),
                   :minutes
            FROM due
            ON CONFLICT (rezervare_id, memento_minute) DO NOTHING
            RETURNING utilizator_id, mesaj
            """)
        .param("now", now)
        .param("lowerBound", lowerBound)
        .param("minutes", minutes)
        .param("label", label)
        .query((row, index) ->
            new NotificationMail(row.getLong("utilizator_id"), row.getString("mesaj")))
        .list();
  }

  Optional<String> findActiveEmail(long userId) {
    return jdbc.sql("SELECT email FROM utilizator WHERE id = :id AND activ")
        .param("id", userId)
        .query(String.class)
        .optional();
  }
}
