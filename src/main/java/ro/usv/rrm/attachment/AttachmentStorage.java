package ro.usv.rrm.attachment;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Salvează, citește și șterge fișierele atașamentelor din directorul configurat. */
@Slf4j
@Component
@RequiredArgsConstructor
class AttachmentStorage {

  private final AttachmentProperties properties;

  /** Copiază fișierul în director sub un nume nou și întoarce acel nume. */
  String save(InputStream content) {
    String storedName = UUID.randomUUID() + ".pdf";
    try {
      Files.createDirectories(properties.directory());
      Files.copy(content, path(storedName), StandardCopyOption.REPLACE_EXISTING);
      return storedName;
    } catch (IOException e) {
      throw new UncheckedIOException("Atașamentul nu a putut fi salvat", e);
    }
  }

  Path path(String storedName) {
    return properties.directory().resolve(storedName);
  }

  void delete(String storedName) {
    try {
      Files.deleteIfExists(path(storedName));
    } catch (IOException e) {
      // Rândul din DB e deja șters; un fișier rămas pe disc nu strică nimic.
      log.warn("Fișierul atașamentului {} nu a putut fi șters", storedName, e);
    }
  }
}
