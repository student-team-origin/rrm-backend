package ro.usv.rrm.attachment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Un fișier PDF atașat unei resurse (fișă tehnică, regulament). Fișierul stă pe disc. */
@Entity
@Table(name = "atasament")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Attachment {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Setter(AccessLevel.NONE)
  private Long id;

  @Column(name = "resursa_id", nullable = false, updatable = false)
  private Long resourceId;

  /** Numele original al fișierului, afișat utilizatorului. */
  @Column(name = "nume_fisier", nullable = false, length = 200)
  private String fileName;

  /** Numele fișierului în directorul de atașamente (generat, nu cel trimis de utilizator). */
  @Column(name = "cale", nullable = false, length = 300)
  private String storedName;

  @Column(name = "data_incarcare", nullable = false, insertable = false, updatable = false)
  @Setter(AccessLevel.NONE)
  private Instant uploadedAt;

  public Attachment(Long resourceId, String fileName, String storedName) {
    this.resourceId = resourceId;
    this.fileName = fileName;
    this.storedName = storedName;
  }
}
