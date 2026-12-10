package ro.usv.rrm.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import ro.usv.rrm.auth.JwtService;
import ro.usv.rrm.auth.UserSession;
import ro.usv.rrm.auth.UserSessionRepository;
import ro.usv.rrm.user.UserRepository;

/**
 * TO-48: valorile din {@code GET /reports/usage} pe un set mic de rezervări din martie 2031, unde
 * datele de test nu au nimic, plus o verificare cu SQL direct pe datele de test.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ReportIntegrationTest {

  private static final String USAGE = "/api/v1/reports/usage";
  private static final String EXPORT = "/api/v1/reports/export";
  private static final String FROM = "2031-03-03";
  private static final String TO = "2031-03-16";
  private static final long ADMIN = 1;
  private static final long LAB2_MANAGER = 3;
  private static final long COORDINATOR_GRANT2 = 5;
  private static final long STUDENT = 8;

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JwtService jwt;
  @Autowired private UserRepository users;
  @Autowired private UserSessionRepository sessions;
  @Autowired private Clock clock;

  private final List<Long> sessionIds = new ArrayList<>();

  @BeforeEach
  void insertReservations() {
    // resursa 1 (Braț robotic UR5) și 2 sunt în laboratorul 1; resursele 3, 4 (Osciloscop) în 2.
    insert(1, 8, 2, "Finalizata", "2031-03-03T10:00+02:00", 2, true);
    insert(1, 8, 2, "AnulataAutomat", "2031-03-04T10:00+02:00", 2, false);
    insert(4, 6, 1, "Aprobata", "2031-03-10T10:00+02:00", 1.5, false);
    // Duminică seara, ora României: intră în ultima zi a perioadei, săptămâna 11.
    insert(4, 8, 2, "Activa", "2031-03-16T20:30+02:00", 3, true);
    // Nu contează: respinsă, în așteptare, sau după sfârșitul perioadei (luni, 00:30).
    insert(2, 8, 2, "Respinsa", "2031-03-11T10:00+02:00", 4, false);
    insert(2, 8, 2, "InAsteptareCoordonator", "2031-03-11T14:00+02:00", 1, false);
    insert(3, 8, 2, "Aprobata", "2031-03-17T00:30+02:00", 1, false);
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("DELETE FROM rezervare WHERE scop = 'TO-48 test'");
    sessions.deleteAllById(sessionIds);
  }

  @Test
  void usage_admin_returnsAllIndicators() throws Exception {
    usage(ADMIN, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.oreRezervate").value(8.5))
        .andExpect(jsonPath("$.rataUtilizare").value(0.59))
        .andExpect(jsonPath("$.numarRezervari").value(4))
        .andExpect(jsonPath("$.neprezentari").value(1))
        .andExpect(jsonPath("$.orePeSaptamana.length()").value(2))
        .andExpect(jsonPath("$.orePeSaptamana[0].saptamana").value("2031-W10"))
        .andExpect(jsonPath("$.orePeSaptamana[0].ore").value(4))
        .andExpect(jsonPath("$.orePeSaptamana[1].saptamana").value("2031-W11"))
        .andExpect(jsonPath("$.orePeSaptamana[1].ore").value(4.5))
        .andExpect(jsonPath("$.distributieLaboratoare[0].laborator").value("Laborator Electronică"))
        .andExpect(jsonPath("$.distributieLaboratoare[0].procent").value(52.9))
        .andExpect(jsonPath("$.distributieLaboratoare[1].laborator").value("Laborator Robotică"))
        .andExpect(jsonPath("$.distributieLaboratoare[1].procent").value(47.1))
        .andExpect(jsonPath("$.topResurse[0].resursa").value("Osciloscop Rigol DS1054"))
        .andExpect(jsonPath("$.topResurse[0].ore").value(4.5))
        .andExpect(jsonPath("$.topResurse[1].resursa").value("Braț robotic UR5"))
        .andExpect(jsonPath("$.topResurse[1].ore").value(4));
  }

  @Test
  void usage_filters_restrictReservations() throws Exception {
    usage(ADMIN, "&laboratorId=2")
        .andExpect(jsonPath("$.oreRezervate").value(4.5))
        .andExpect(jsonPath("$.numarRezervari").value(2));
    usage(ADMIN, "&grantId=1")
        .andExpect(jsonPath("$.oreRezervate").value(1.5))
        .andExpect(jsonPath("$.rataUtilizare").value(0));
    usage(ADMIN, "&utilizatorId=8")
        .andExpect(jsonPath("$.oreRezervate").value(7))
        .andExpect(jsonPath("$.neprezentari").value(1));
  }

  @Test
  void usage_emptyPeriod_returnsZeros() throws Exception {
    mvc.perform(
            get(USAGE + "?from=2031-01-01&to=2031-01-31")
                .header("Authorization", authorization(ADMIN)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.oreRezervate").value(0))
        .andExpect(jsonPath("$.rataUtilizare").value(0))
        .andExpect(jsonPath("$.topResurse").isEmpty());
  }

  @Test
  void usage_scopedRoles_seeOnlyTheirData() throws Exception {
    usage(COORDINATOR_GRANT2, "&grantId=2").andExpect(status().isOk());
    usage(COORDINATOR_GRANT2, "&grantId=1").andExpect(status().isForbidden());
    usage(LAB2_MANAGER, "&laboratorId=2")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.oreRezervate").value(4.5));
    usage(LAB2_MANAGER, "&laboratorId=1").andExpect(status().isForbidden());
    usage(STUDENT, "&utilizatorId=8").andExpect(status().isOk());
    usage(STUDENT, "&utilizatorId=6").andExpect(status().isForbidden());
    usage(STUDENT, "").andExpect(status().isForbidden());
  }

  @Test
  void usage_invalidPeriod_returns400() throws Exception {
    String admin = authorization(ADMIN);
    mvc.perform(get(USAGE + "?from=2031-03-16&to=2031-03-03").header("Authorization", admin))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INTERVAL_INVALID"));
    mvc.perform(get(USAGE + "?from=2030-01-01&to=2031-03-03").header("Authorization", admin))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INTERVAL_INVALID"));
    mvc.perform(get(USAGE + "?from=2031-03-16").header("Authorization", admin))
        .andExpect(status().isBadRequest());
  }

  @Test
  void usage_seedData_matchesVerificationQueries() throws Exception {
    ZoneId zone = ZoneId.of("Europe/Bucharest");
    LocalDate today = LocalDate.now(clock.withZone(zone));
    LocalDate from = today.minusDays(30);
    LocalDate to = today.plusDays(30);
    String where =
        " FROM rezervare WHERE stare IN ('Aprobata', 'Activa', 'Finalizata', 'AnulataAutomat')"
            + " AND start >= ? AND start < ?";
    OffsetDateTime start = from.atStartOfDay(zone).toOffsetDateTime();
    OffsetDateTime end = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
    Integer count = jdbc.queryForObject("SELECT count(*)" + where, Integer.class, start, end);
    BigDecimal hours =
        jdbc.queryForObject(
            "SELECT coalesce(sum(ore_solicitate), 0)" + where, BigDecimal.class, start, end);
    Integer noShows =
        jdbc.queryForObject(
            "SELECT count(*)" + where + " AND stare = 'AnulataAutomat'", Integer.class, start, end);

    String json =
        mvc.perform(
                get(USAGE + "?from=" + from + "&to=" + to)
                    .header("Authorization", authorization(ADMIN)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(((Number) JsonPath.read(json, "$.numarRezervari")).intValue()).isEqualTo(count);
    assertThat(((Number) JsonPath.read(json, "$.neprezentari")).intValue()).isEqualTo(noShows);
    assertThat(new BigDecimal(JsonPath.read(json, "$.oreRezervate").toString()))
        .isEqualByComparingTo(hours);
  }

  @Test
  void exportPdf_opensAndShowsOnlyFilteredData() throws Exception {
    byte[] bytes =
        export(ADMIN, "pdf", "&laboratorId=1&grantId=2&utilizatorId=8")
            .andExpect(status().isOk())
            .andExpect(content().contentType("application/pdf"))
            .andExpect(
                header()
                    .string(
                        "Content-Disposition",
                        "attachment; filename=\"raport-utilizare-2031-03-03_2031-03-16.pdf\""))
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    PdfReader reader = new PdfReader(bytes);
    try {
      String text = new PdfTextExtractor(reader).getTextFromPage(1);
      assertThat(text)
          .contains("Braț robotic UR5", "Laborator Robotică", "2031-W10", "Ore rezervate")
          .doesNotContain("Osciloscop", "Laborator Electronică", "2031-W11");
    } finally {
      reader.close();
    }
  }

  @Test
  void exportXlsx_opensAndKeepsFilteredTotalsNumeric() throws Exception {
    byte[] bytes =
        export(STUDENT, "xlsx", "&laboratorId=2&grantId=2&utilizatorId=8")
            .andExpect(status().isOk())
            .andExpect(
                content()
                    .contentType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
      var indicators = workbook.getSheet("Indicatori");
      assertThat(indicators.getRow(1).getCell(1).getNumericCellValue()).isEqualTo(3);
      assertThat(indicators.getRow(3).getCell(1).getNumericCellValue()).isEqualTo(1);
      var resources = workbook.getSheet("Top resurse");
      assertThat(resources.getLastRowNum()).isEqualTo(1);
      assertThat(resources.getRow(1).getCell(0).getStringCellValue())
          .isEqualTo("Osciloscop Rigol DS1054");
    }
  }

  @Test
  void export_rejectsOtherUsersAndInvalidFormats() throws Exception {
    export(STUDENT, "pdf", "&utilizatorId=6").andExpect(status().isForbidden());
    export(STUDENT, "xlsx", "").andExpect(status().isForbidden());
    export(ADMIN, "csv", "")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("FORMAT_INVALID"));
  }

  private ResultActions export(long userId, String format, String filters) throws Exception {
    return mvc.perform(
        get(EXPORT + "?from=" + FROM + "&to=" + TO + "&format=" + format + filters)
            .header("Authorization", authorization(userId)));
  }

  private ResultActions usage(long userId, String filters) throws Exception {
    return mvc.perform(
        get(USAGE + "?from=" + FROM + "&to=" + TO + filters)
            .header("Authorization", authorization(userId)));
  }

  private void insert(
      long resourceId,
      long userId,
      long grantId,
      String state,
      String start,
      double hours,
      boolean checkedIn) {
    OffsetDateTime begin = OffsetDateTime.parse(start);
    OffsetDateTime end = begin.plusMinutes((long) (hours * 60));
    jdbc.update(
        """
        INSERT INTO rezervare (solicitant_id, resursa_id, grant_id, stare, start, sfarsit,
            ore_solicitate, scop, data_check_in)
        VALUES (?, ?, ?, ?, ?, ?, ?, 'TO-48 test', ?)
        """,
        userId,
        resourceId,
        grantId,
        state,
        begin,
        end,
        BigDecimal.valueOf(hours),
        checkedIn ? begin.plusMinutes(5) : null);
  }

  /** Token valid fără login, ca testul să nu depindă de 2FA-ul conturilor din datele de test. */
  private String authorization(long userId) {
    var now = clock.instant();
    var tokenId = UUID.randomUUID();
    var session =
        sessions.save(
            new UserSession(
                users.getReferenceById(userId), tokenId, now, now.plus(Duration.ofHours(1))));
    sessionIds.add(session.getId());
    return "Bearer " + jwt.issueAccessToken(userId, tokenId).value();
  }
}
