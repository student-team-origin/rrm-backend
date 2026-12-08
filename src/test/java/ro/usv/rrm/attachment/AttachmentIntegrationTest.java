package ro.usv.rrm.attachment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import ro.usv.rrm.auth.JwtService;
import ro.usv.rrm.auth.UserSession;
import ro.usv.rrm.auth.UserSessionRepository;
import ro.usv.rrm.user.UserRepository;

/**
 * TO-37: încărcare, listare, descărcare și ștergere de PDF-uri pe resurse. Resursa 1 e în
 * laboratorul 1, resursa 4 în laboratorul 2 (responsabil: utilizatorul 3).
 */
@SpringBootTest
@AutoConfigureMockMvc
class AttachmentIntegrationTest {

  private static final String API = "/api/v1";
  private static final byte[] PDF =
      "%PDF-1.4\n% fișă tehnică de test\n%%EOF\n".getBytes(StandardCharsets.UTF_8);
  private static final long ADMIN = 1;
  private static final long LAB2_MANAGER = 3;
  private static final long STUDENT = 8;

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JwtService jwt;
  @Autowired private UserRepository users;
  @Autowired private UserSessionRepository sessions;
  @Autowired private AttachmentProperties properties;
  @Autowired private Clock clock;

  private final List<Long> sessionIds = new ArrayList<>();

  @AfterEach
  void cleanUp() {
    jdbc.update("DELETE FROM atasament WHERE nume_fisier LIKE 'to37-%'");
    sessions.deleteAllById(sessionIds);
  }

  @Test
  void uploadedPdf_appearsInListCanBeDownloadedAndDeleted() throws Exception {
    String manager = authorization(LAB2_MANAGER);
    String json =
        upload(4, manager, pdf("to37-fisa.pdf", PDF))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.numeFisier").value("to37-fisa.pdf"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    int id = JsonPath.read(json, "$.id");
    assertThat((String) JsonPath.read(json, "$.url")).isEqualTo(API + "/attachments/" + id);
    String storedName =
        jdbc.queryForObject("SELECT cale FROM atasament WHERE id = ?", String.class, id);
    assertThat(Files.exists(properties.directory().resolve(storedName))).isTrue();

    // Oricine e autentificat vede lista și poate descărca fișierul.
    String student = authorization(STUDENT);
    mvc.perform(get(API + "/resources/4/attachments").header("Authorization", student))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id == %d)].numeFisier".formatted(id)).value("to37-fisa.pdf"));
    mvc.perform(get(API + "/attachments/" + id).header("Authorization", student))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.APPLICATION_PDF))
        .andExpect(
            header()
                .string(
                    "Content-Disposition", startsWith("attachment; filename=\"to37-fisa.pdf\"")))
        .andExpect(content().bytes(PDF));

    mvc.perform(delete(API + "/attachments/" + id).header("Authorization", student))
        .andExpect(status().isForbidden());
    mvc.perform(delete(API + "/attachments/" + id).header("Authorization", manager))
        .andExpect(status().isNoContent());
    mvc.perform(get(API + "/attachments/" + id).header("Authorization", student))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("ATASAMENT_INEXISTENT"));
    assertThat(Files.exists(properties.directory().resolve(storedName))).isFalse();
  }

  @Test
  void upload_withoutRightsOnResource_returns403() throws Exception {
    upload(4, authorization(STUDENT), pdf("to37-student.pdf", PDF))
        .andExpect(status().isForbidden());
    // Responsabilul laboratorului 2 nu poate încărca la o resursă din laboratorul 1.
    upload(1, authorization(LAB2_MANAGER), pdf("to37-alt-lab.pdf", PDF))
        .andExpect(status().isForbidden());
  }

  @Test
  void upload_fileThatIsNotPdf_returns400() throws Exception {
    byte[] text = "nu sunt un pdf".getBytes(StandardCharsets.UTF_8);

    upload(4, authorization(ADMIN), pdf("to37-fals.pdf", text))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("FISIER_NU_ESTE_PDF"));
  }

  @Test
  void upload_fileLargerThan10Mb_returns400() throws Exception {
    byte[] big = new byte[10 * 1024 * 1024 + 1];
    System.arraycopy(PDF, 0, big, 0, PDF.length);

    upload(4, authorization(ADMIN), pdf("to37-mare.pdf", big))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("FISIER_PREA_MARE"));
  }

  @Test
  void upload_emptyFile_returns400() throws Exception {
    upload(4, authorization(ADMIN), pdf("to37-gol.pdf", new byte[0]))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("FISIER_GOL"));
  }

  @Test
  void upload_pathInFileName_keepsOnlyTheName() throws Exception {
    upload(4, authorization(ADMIN), pdf("../../to37-cale.pdf", PDF))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.numeFisier").value("to37-cale.pdf"));
  }

  @Test
  void unknownResourceOrAttachment_returns404() throws Exception {
    String admin = authorization(ADMIN);
    upload(999, admin, pdf("to37-x.pdf", PDF))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("RESURSA_INEXISTENTA"));
    mvc.perform(get(API + "/resources/999/attachments").header("Authorization", admin))
        .andExpect(status().isNotFound());
    mvc.perform(delete(API + "/attachments/999999").header("Authorization", admin))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("ATASAMENT_INEXISTENT"));
  }

  private ResultActions upload(long resourceId, String authorization, MockMultipartFile file)
      throws Exception {
    return mvc.perform(
        multipart(API + "/resources/" + resourceId + "/attachments")
            .file(file)
            .header("Authorization", authorization));
  }

  private static MockMultipartFile pdf(String name, byte[] content) {
    return new MockMultipartFile("fisier", name, MediaType.APPLICATION_PDF_VALUE, content);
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
