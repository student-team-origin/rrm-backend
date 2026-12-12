package ro.usv.rrm.auth;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class PasswordChallengeRepository {

  private final JdbcClient jdbc;

  boolean issue(long userId, String purpose, String hash, Instant now, Instant expires) {
    return jdbc.sql(
                """
                insert into provocare_parola (utilizator_id, tip, token_hash, emisa_la, expira_la)
                values (:user, :purpose, :hash, :now, :expires)
                on conflict (utilizator_id, tip) do update
                set token_hash = excluded.token_hash, emisa_la = excluded.emisa_la,
                    expira_la = excluded.expira_la
                where excluded.tip = 'INITIAL'
                   or provocare_parola.emisa_la <= excluded.emisa_la - interval '1 minute'
                """)
            .param("user", userId)
            .param("purpose", purpose)
            .param("hash", hash)
            .param("now", now.atOffset(ZoneOffset.UTC))
            .param("expires", expires.atOffset(ZoneOffset.UTC))
            .update()
        == 1;
  }

  Optional<Long> owner(String hash, String purpose, Instant now) {
    return jdbc.sql(
            """
            select utilizator_id from provocare_parola
            where token_hash = :hash and tip = :purpose and expira_la > :now
            """)
        .param("hash", hash)
        .param("purpose", purpose)
        .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
        .query(Long.class)
        .optional();
  }

  void revokeCredentials(long userId) {
    jdbc.sql("delete from provocare_parola where utilizator_id = :user")
        .param("user", userId)
        .update();
    jdbc.sql("delete from provocare_doi_factori where utilizator_id = :user")
        .param("user", userId)
        .update();
    jdbc.sql("delete from dispozitiv_incredere where utilizator_id = :user")
        .param("user", userId)
        .update();
  }
}
