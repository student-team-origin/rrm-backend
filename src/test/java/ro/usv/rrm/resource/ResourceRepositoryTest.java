package ro.usv.rrm.resource;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Verifică filtrele catalogului și interogarea nativă pe datele de test din migrarea V2 (6 resurse:
 * 1–3 în Laborator Robotică, 4–6 în Laborator Electronică; resursa 6 în mentenanță).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ResourceRepositoryTest {

  private static final PageRequest FIRST_PAGE = PageRequest.of(0, 20, Sort.by("id"));

  @Autowired private ResourceRepository resourceRepository;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void findAll_noFilters_returnsWholeCatalog() {
    Page<Resource> page = search(new ResourceFilter(null, null, null, null, null));

    assertThat(page.getTotalElements()).isEqualTo(6);
  }

  @Test
  void findAll_textInSpecificationsWithOtherCase_matches() {
    // „Universal Robots” apare doar în specificațiile resursei 1.
    Page<Resource> page = search(new ResourceFilter("UNIVERSAL robots", null, null, null, null));

    assertThat(page.getContent()).extracting(Resource::getId).containsExactly(1L);
  }

  @Test
  void findAll_textInName_matches() {
    Page<Resource> page = search(new ResourceFilter("osciloscop", null, null, null, null));

    assertThat(page.getContent()).extracting(Resource::getId).containsExactly(4L);
  }

  @Test
  void findAll_combinedFilters_matchAll() {
    // Categoria 2 (Echipament) are resursele 1, 4, 5, 6; doar 4 și 5 sunt active în laboratorul 2.
    Page<Resource> page = search(new ResourceFilter(null, 2L, 2L, ResourceStatus.ACTIVE, null));

    assertThat(page.getContent()).extracting(Resource::getId).containsExactly(4L, 5L);
  }

  @Test
  void findAll_statusFilter_usesDatabaseValue() {
    Page<Resource> page =
        search(new ResourceFilter(null, null, null, ResourceStatus.MAINTENANCE, null));

    assertThat(page.getContent()).extracting(Resource::getId).containsExactly(6L);
  }

  @Test
  void findAll_likeWildcardInText_isMatchedLiterally() {
    Page<Resource> page = search(new ResourceFilter("%", null, null, null, null));

    assertThat(page.getTotalElements()).isZero();
  }

  @Test
  void availabilityIncludesPreparationOverMidnightAndUsesLocalDayBoundaries() {
    // Noaptea schimbării la ora de vară: rezervarea se termină cu 5 minute înainte de miezul
    // nopții, dar cele 15 minute de pregătire ocupă primele 10 minute din ziua următoare.
    LocalDate day = LocalDate.of(2028, 3, 26);
    OffsetDateTime start = OffsetDateTime.parse("2028-03-25T23:45:00+02:00");
    jdbc.update(
        """
        INSERT INTO rezervare (solicitant_id, resursa_id, grant_id, stare, start,
          sfarsit, ore_solicitate, scop)
        VALUES (7, 1, 1, 'Aprobata', ?, ?, 1, 'Verificare TO-36')
        """,
        start,
        start.plusMinutes(10));

    assertThat(search(new ResourceFilter("UR5", 2L, 1L, null, day)).getContent()).isEmpty();
    assertThat(search(new ResourceFilter("UR5", 2L, 1L, null, day.plusDays(1))).getContent())
        .extracting(Resource::getId)
        .containsExactly(1L);
    assertThat(
            search(new ResourceFilter(null, null, null, ResourceStatus.MAINTENANCE, day))
                .getContent())
        .isEmpty();
  }

  @Test
  void hasReservations_reflectsReservationTable() {
    assertThat(resourceRepository.hasReservations(1L)).isTrue();
    assertThat(resourceRepository.hasReservations(3L)).isFalse();
  }

  private Page<Resource> search(ResourceFilter filter) {
    return resourceRepository.findAll(ResourceSpecifications.matching(filter), FIRST_PAGE);
  }
}
