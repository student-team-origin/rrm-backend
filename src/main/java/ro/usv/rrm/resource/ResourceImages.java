package ro.usv.rrm.resource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import ro.usv.rrm.common.error.ApiException;

/** Citește și scrie imaginile separat de datele folosite pentru listarea catalogului. */
@Component
@RequiredArgsConstructor
class ResourceImages {

  static final int MAX_BYTES = 2 * 1024 * 1024;
  private static final int MAX_DIMENSION = 4096;

  private final JdbcClient jdbc;

  record Image(String contentType, byte[] bytes) {}

  Image get(Long resourceId) {
    return jdbc.sql("SELECT tip_media, continut FROM imagine_resursa WHERE resursa_id = :id")
        .param("id", resourceId)
        .query((row, index) -> new Image(row.getString("tip_media"), row.getBytes("continut")))
        .optional()
        .orElseThrow(() -> ApiException.notFound("IMAGINE_INEXISTENTA", "Resursa nu are imagine."));
  }

  void apply(Resource resource, String encoded) {
    if (encoded == null) {
      return;
    }
    if (encoded.isEmpty()) {
      jdbc.sql("DELETE FROM imagine_resursa WHERE resursa_id = :id")
          .param("id", resource.getId())
          .update();
      resource.setImageAvailable(false);
      return;
    }
    Image image = decode(encoded);
    jdbc.sql(
            """
            INSERT INTO imagine_resursa (resursa_id, tip_media, continut)
            VALUES (:id, :media, :bytes)
            ON CONFLICT (resursa_id) DO UPDATE
            SET tip_media = EXCLUDED.tip_media, continut = EXCLUDED.continut
            """)
        .param("id", resource.getId())
        .param("media", image.contentType())
        .param("bytes", image.bytes())
        .update();
    resource.setImageAvailable(true);
  }

  static Image decode(String encoded) {
    try {
      byte[] bytes = Base64.getDecoder().decode(encoded);
      if (bytes.length > MAX_BYTES) {
        throw invalid();
      }
      try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
        var readers = ImageIO.getImageReaders(input);
        if (!readers.hasNext()) {
          throw invalid();
        }
        var reader = readers.next();
        try {
          final String contentType =
              switch (reader.getFormatName().toLowerCase(Locale.ROOT)) {
                case "png" -> MediaType.IMAGE_PNG_VALUE;
                case "jpeg" -> MediaType.IMAGE_JPEG_VALUE;
                default -> throw invalid();
              };
          reader.setInput(input, true, true);
          if (reader.getWidth(0) > MAX_DIMENSION || reader.getHeight(0) > MAX_DIMENSION) {
            throw invalid();
          }
          // Decodifică rasterul pentru a refuza fișierele care au doar un antet de imagine valid.
          reader.read(0).flush();
          return new Image(contentType, bytes);
        } finally {
          reader.dispose();
        }
      }
    } catch (IOException | IllegalArgumentException e) {
      throw invalid();
    }
  }

  private static ApiException invalid() {
    return ApiException.badRequest(
        "IMAGINE_INVALIDA", "Alege o imagine PNG sau JPEG de maximum 2 MiB și 4096 × 4096 pixeli.");
  }
}
