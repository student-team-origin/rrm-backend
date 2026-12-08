package ro.usv.rrm.report;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Interogările pentru rapoarte, direct în SQL: grupările sunt mai simple decât în JPQL. */
@Repository
@RequiredArgsConstructor
class ReportRepository {

  private final JdbcClient jdbc;

  /**
   * Rezervările care contează în statistici (aprobate, active, finalizate, anulate automat) care
   * încep în {@code [from, to)}, grupate pe resursă, laborator, săptămână ISO și stare.
   */
  List<UsageRow> usage(Instant from, Instant to, Long laboratoryId, Long grantId, Long userId) {
    return jdbc.sql(
            """
            SELECT res.denumire AS resource, l.denumire AS laboratory,
                   to_char(r.start AT TIME ZONE 'Europe/Bucharest', 'IYYY-"W"IW') AS week,
                   r.stare AS status, sum(r.ore_solicitate) AS hours, count(*) AS count
            FROM rezervare r
            JOIN resursa res ON res.id = r.resursa_id
            JOIN laborator l ON l.id = res.laborator_id
            WHERE r.stare IN ('Aprobata', 'Activa', 'Finalizata', 'AnulataAutomat')
              AND r.start >= :from AND r.start < :to
              AND (CAST(:laboratoryId AS BIGINT) IS NULL OR res.laborator_id = :laboratoryId)
              AND (CAST(:grantId AS BIGINT) IS NULL OR r.grant_id = :grantId)
              AND (CAST(:userId AS BIGINT) IS NULL OR r.solicitant_id = :userId)
            GROUP BY res.denumire, l.denumire, week, r.stare
            """)
        .param("from", Timestamp.from(from))
        .param("to", Timestamp.from(to))
        .param("laboratoryId", laboratoryId)
        .param("grantId", grantId)
        .param("userId", userId)
        .query(UsageRow.class)
        .list();
  }
}
