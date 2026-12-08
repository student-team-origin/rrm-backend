package ro.usv.rrm.resource;

/**
 * Anulează rezervările viitoare ale unei resurse care nu mai poate fi folosită (TO-38).
 *
 * <p>Interfața stă în modulul de resurse și e implementată de modulul de rezervări, pentru că
 * {@code ReservationService} depinde deja de {@link ResourceService} și invers ar fi un ciclu.
 */
public interface AffectedReservations {

  /**
   * Anulează rezervările în așteptare sau aprobate care încă nu au început și anunță utilizatorii.
   *
   * @param resource resursa, deja blocată în tranzacția curentă
   * @param reason motivul dat la schimbarea stării, poate fi {@code null}
   * @return câte rezervări au fost anulate
   */
  int cancelFuture(Resource resource, String reason);
}
