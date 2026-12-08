package ro.usv.rrm.attachment;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import ro.usv.rrm.attachment.dto.AttachmentResponse;
import ro.usv.rrm.common.config.RrmProperties;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.resource.ResourceService;

/** Atașamentele PDF ale resurselor (TO-37). */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttachmentService {

  /** Orice fișier PDF începe cu acești octeți. */
  private static final byte[] PDF_SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);

  private static final int MAX_FILE_NAME = 200;

  private final AttachmentRepository attachmentRepository;
  private final AttachmentStorage storage;
  private final AttachmentProperties properties;
  private final ResourceService resourceService;
  private final RrmProperties rrmProperties;

  /**
   * Atașamentele resursei, în ordinea încărcării.
   *
   * @throws ApiException 404 {@code RESURSA_INEXISTENTA}
   */
  @Transactional(readOnly = true)
  public List<AttachmentResponse> list(Long resourceId) {
    resourceService.findById(resourceId);
    return attachmentRepository.findByResourceIdOrderById(resourceId).stream()
        .map(this::toResponse)
        .toList();
  }

  /**
   * Salvează un fișier PDF de cel mult {@code rrm.attachments.max-size} pentru resursă.
   *
   * @throws ApiException 404 {@code RESURSA_INEXISTENTA}; 400 {@code FISIER_GOL}, {@code
   *     FISIER_PREA_MARE} sau {@code FISIER_NU_ESTE_PDF}
   */
  @Transactional
  public AttachmentResponse upload(Long resourceId, MultipartFile file) {
    resourceService.findById(resourceId);
    if (file == null || file.isEmpty()) {
      throw ApiException.badRequest("FISIER_GOL", "Alege un fișier PDF.");
    }
    if (file.getSize() > properties.maxSize().toBytes()) {
      throw tooLarge(properties.maxSize().toMegabytes());
    }
    if (!isPdf(file)) {
      throw ApiException.badRequest("FISIER_NU_ESTE_PDF", "Se pot încărca doar fișiere PDF.");
    }
    String storedName;
    try (InputStream content = file.getInputStream()) {
      storedName = storage.save(content);
    } catch (IOException e) {
      throw new IllegalStateException("Fișierul încărcat nu a putut fi citit", e);
    }
    // Dacă tranzacția nu ajunge la commit, fișierul salvat nu mai are rând în DB.
    afterRollback(() -> storage.delete(storedName));
    Attachment attachment =
        attachmentRepository.save(
            new Attachment(resourceId, fileName(file.getOriginalFilename()), storedName));
    log.info("Atașamentul {} a fost adăugat la resursa {}", attachment.getId(), resourceId);
    return toResponse(attachment);
  }

  /**
   * Fișierul atașamentului, pentru descărcare.
   *
   * @throws ApiException 404 {@code ATASAMENT_INEXISTENT}
   */
  @Transactional(readOnly = true)
  public AttachmentFile download(Long id) {
    Attachment attachment = get(id);
    var path = storage.path(attachment.getStoredName());
    if (!Files.isReadable(path)) {
      log.error("Lipsește fișierul atașamentului {}", id);
      throw notFound(id);
    }
    return new AttachmentFile(attachment.getFileName(), new FileSystemResource(path));
  }

  /**
   * Șterge atașamentul; fișierul de pe disc se șterge după commit.
   *
   * @throws ApiException 404 {@code ATASAMENT_INEXISTENT}
   */
  @Transactional
  public void delete(Long id) {
    Attachment attachment = get(id);
    attachmentRepository.delete(attachment);
    String storedName = attachment.getStoredName();
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            storage.delete(storedName);
          }
        });
    log.info("Atașamentul {} a fost șters", id);
  }

  /** Numele afișat și conținutul unui atașament. */
  public record AttachmentFile(String fileName, FileSystemResource content) {}

  private Attachment get(Long id) {
    return attachmentRepository.findById(id).orElseThrow(() -> notFound(id));
  }

  private AttachmentResponse toResponse(Attachment attachment) {
    return AttachmentResponse.from(attachment, rrmProperties.apiPrefix());
  }

  private static boolean isPdf(MultipartFile file) {
    // Nu ne bazăm pe extensie sau pe Content-Type, le trimite clientul; verificăm conținutul.
    try (InputStream content = file.getInputStream()) {
      return Arrays.equals(content.readNBytes(PDF_SIGNATURE.length), PDF_SIGNATURE);
    } catch (IOException e) {
      return false;
    }
  }

  private static String fileName(String original) {
    String name = StringUtils.getFilename(StringUtils.cleanPath(String.valueOf(original))).strip();
    if (name.isEmpty() || "null".equals(name)) {
      name = "document.pdf";
    }
    return name.length() > MAX_FILE_NAME ? name.substring(name.length() - MAX_FILE_NAME) : name;
  }

  private static void afterRollback(Runnable action) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCompletion(int status) {
            if (status != STATUS_COMMITTED) {
              action.run();
            }
          }
        });
  }

  static ApiException tooLarge(long maxMegabytes) {
    return ApiException.badRequest(
        "FISIER_PREA_MARE", "Fișierul poate avea cel mult " + maxMegabytes + " MB.");
  }

  private static ApiException notFound(Long id) {
    return ApiException.notFound(
        "ATASAMENT_INEXISTENT", "Atașamentul cu id-ul " + id + " nu există.");
  }
}
