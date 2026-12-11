package ro.usv.rrm.resource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.resource.dto.CreateResourceRequest;

@SpringBootTest
class ResourceImagesIntegrationTest {

  @Autowired private ResourceService resources;
  @Autowired private ResourceImages images;
  @Autowired private JdbcClient jdbc;

  @Test
  @Transactional
  void preservesReplacesAndRemovesImageWhileKeepingTheIcon() throws IOException {
    byte[] png = imageBytes("png");
    byte[] jpeg = imageBytes("jpeg");
    var created = resources.create(request(ResourceIcon.Microscopie, encode(png)));
    Long id = created.id();

    assertThat(created.imagineDisponibila()).isTrue();
    assertThat(created.pictograma()).isEqualTo(ResourceIcon.Microscopie);
    assertThat(images.get(id).bytes()).isEqualTo(png);
    assertThat(images.get(id).contentType()).isEqualTo("image/png");
    assertThat(resources.update(id, request(null, null)).imagineDisponibila()).isTrue();

    assertThat(resources.update(id, request(null, encode(jpeg))).imagineDisponibila()).isTrue();
    assertThat(images.get(id).bytes()).isEqualTo(jpeg);
    assertThat(images.get(id).contentType()).isEqualTo("image/jpeg");

    var removed = resources.update(id, request(null, ""));
    assertThat(removed.imagineDisponibila()).isFalse();
    assertThat(removed.pictograma()).isEqualTo(ResourceIcon.Microscopie);
    assertThatThrownBy(() -> images.get(id))
        .isInstanceOfSatisfying(
            ApiException.class,
            error -> assertThat(error.getCode()).isEqualTo("IMAGINE_INEXISTENTA"));
  }

  @Test
  void invalidImageRollsBackResourceCreation() {
    assertThatThrownBy(() -> resources.create(request(null, encode(new byte[] {1, 2, 3}))))
        .isInstanceOfSatisfying(
            ApiException.class, error -> assertThat(error.getCode()).isEqualTo("IMAGINE_INVALIDA"));
    assertThat(
            jdbc.sql("SELECT count(*) FROM resursa WHERE denumire = 'TO-98 imagine de test'")
                .query(Integer.class)
                .single())
        .isZero();
  }

  private static CreateResourceRequest request(ResourceIcon icon, String image) {
    return new CreateResourceRequest("TO-98 imagine de test", null, 1L, 1L, 0, null, icon, image);
  }

  private static byte[] imageBytes(String format) throws IOException {
    var output = new ByteArrayOutputStream();
    ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), format, output);
    return output.toByteArray();
  }

  private static String encode(byte[] bytes) {
    return Base64.getEncoder().encodeToString(bytes);
  }
}
