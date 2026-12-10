package ro.usv.rrm.grant;

import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import ro.usv.rrm.grant.dto.GrantMemberResponse;

/** Persistă apartenența la grant și rolul asociat coordonatorului. */
@Repository
@RequiredArgsConstructor
class GrantMembershipRepository {

  private final JdbcClient jdbc;

  List<GrantMemberResponse> findMembers(long grantId) {
    return jdbc.sql(
            """
            SELECT u.id, u.nume, m.data_aderare
            FROM membru_grant m JOIN utilizator u ON u.id = m.utilizator_id
            WHERE m.grant_id = :grantId
            ORDER BY u.nume, u.id
            """)
        .param("grantId", grantId)
        .query((row, index) ->
            new GrantMemberResponse(
                row.getLong("id"),
                row.getString("nume"),
                row.getObject("data_aderare", LocalDate.class)))
        .list();
  }

  boolean addMember(long grantId, long userId, LocalDate joinedOn) {
    return jdbc.sql(
                """
                INSERT INTO membru_grant (grant_id, utilizator_id, data_aderare)
                VALUES (:grantId, :userId, :joinedOn)
                ON CONFLICT (grant_id, utilizator_id) DO NOTHING
                """)
            .param("grantId", grantId)
            .param("userId", userId)
            .param("joinedOn", joinedOn)
            .update()
        == 1;
  }

  boolean removeMember(long grantId, long userId) {
    return jdbc.sql(
                """
                DELETE FROM membru_grant WHERE grant_id = :grantId AND utilizator_id = :userId
                """)
            .param("grantId", grantId)
            .param("userId", userId)
            .update()
        == 1;
  }

  void assignCoordinator(long grantId, long userId) {
    jdbc.sql(
            """
            INSERT INTO utilizator_rol (utilizator_id, rol, tip_scop, scop_id)
            VALUES (:userId, 'CoordonatorGrant', 'Grant', :grantId)
            ON CONFLICT (utilizator_id, rol, tip_scop, scop_id) DO NOTHING
            """)
        .param("grantId", grantId)
        .param("userId", userId)
        .update();
  }

  void removeCoordinator(long grantId, long userId) {
    jdbc.sql(
            """
            DELETE FROM utilizator_rol
            WHERE utilizator_id = :userId
              AND rol = 'CoordonatorGrant' AND tip_scop = 'Grant' AND scop_id = :grantId
            """)
        .param("grantId", grantId)
        .param("userId", userId)
        .update();
  }
}
