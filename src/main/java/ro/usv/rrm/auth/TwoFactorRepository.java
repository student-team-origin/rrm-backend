package ro.usv.rrm.auth;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class TwoFactorRepository {

  private final JdbcTemplate jdbc;

  void createChallenge(String hash, long userId, Instant now, Instant expiresAt) {
    jdbc.update(
        "DELETE FROM provocare_doi_factori WHERE utilizator_id = ? AND expira_la <= ?",
        userId,
        timestamp(now));
    jdbc.update(
        """
        INSERT INTO provocare_doi_factori (token_hash, utilizator_id, expira_la) VALUES (?, ?, ?)
        """,
        hash,
        userId,
        timestamp(expiresAt));
  }

  Optional<Challenge> lockChallenge(String hash, long userId, Instant now) {
    return jdbc
        .query(
            """
            SELECT esecuri, cod_email_hash FROM provocare_doi_factori
            WHERE token_hash = ? AND utilizator_id = ? AND expira_la > ? AND esecuri < 5
            FOR UPDATE
            """,
            (rs, row) -> new Challenge(rs.getString("cod_email_hash")),
            hash,
            userId,
            timestamp(now))
        .stream()
        .findFirst();
  }

  void recordFailure(String hash) {
    jdbc.update(
        "UPDATE provocare_doi_factori SET esecuri = esecuri + 1 WHERE token_hash = ?", hash);
  }

  void storeEmailCode(String challengeHash, String codeMac) {
    jdbc.update(
        "UPDATE provocare_doi_factori SET cod_email_hash = ? WHERE token_hash = ?",
        codeMac,
        challengeHash);
  }

  void consumeChallenge(String hash) {
    jdbc.update("DELETE FROM provocare_doi_factori WHERE token_hash = ?", hash);
  }

  boolean consumeTotpStep(long userId, long step, String secret) {
    return jdbc.update(
            """
            UPDATE utilizator SET ultim_pas_totp = ?
            WHERE id = ? AND totp_secret = ? AND doi_factori_activ AND activ
              AND (ultim_pas_totp IS NULL OR ultim_pas_totp < ?)
            """,
            step,
            userId,
            secret,
            step)
        == 1;
  }

  boolean isTrusted(String tokenHash, long userId, Instant now) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
            SELECT EXISTS (
              SELECT 1 FROM dispozitiv_incredere WHERE token_hash = ? AND utilizator_id = ?
                AND expira_la > ?
            )
            """,
            Boolean.class,
            tokenHash,
            userId,
            timestamp(now)));
  }

  void trustDevice(String tokenHash, long userId, Instant now, Instant expiresAt) {
    jdbc.update(
        "DELETE FROM dispozitiv_incredere WHERE utilizator_id = ? AND expira_la <= ?",
        userId,
        timestamp(now));
    jdbc.update(
        """
        INSERT INTO dispozitiv_incredere (token_hash, utilizator_id, expira_la) VALUES (?, ?, ?)
        """,
        tokenHash,
        userId,
        timestamp(expiresAt));
  }

  private static OffsetDateTime timestamp(Instant value) {
    return value.atOffset(ZoneOffset.UTC);
  }

  record Challenge(String emailCodeMac) {}
}
