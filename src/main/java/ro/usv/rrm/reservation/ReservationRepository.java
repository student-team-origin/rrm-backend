package ro.usv.rrm.reservation;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository
    extends JpaRepository<Reservation, Long>, JpaSpecificationExecutor<Reservation> {

  /** Valoarea hint-ului {@code jakarta.persistence.lock.timeout} tradusă în SKIP LOCKED. */
  String SKIP_LOCKED = "-2";

  /**
   * Citește rezervarea și îi blochează rândul ({@code SELECT ... FOR UPDATE}) până la finalul
   * tranzacției, ca anularea să nu se suprapună cu o aprobare sau cu check-in-ul aceleiași
   * rezervări.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT r FROM Reservation r WHERE r.id = :id")
  Optional<Reservation> findByIdForUpdate(@Param("id") Long id);

  /**
   * Pentru listele de detalii (aprobări): încarcă în aceeași interogare resursa, categoria,
   * laboratorul și solicitantul, nu câte o interogare per rezervare.
   */
  @Override
  @EntityGraph(attributePaths = {"resource.category", "resource.laboratory", "requester"})
  List<Reservation> findAll(Specification<Reservation> spec, Sort sort);

  /**
   * Rezervările resursei în stările date al căror interval blocat ({@code start} – {@code
   * sfarsit_blocat}) se suprapune cu {@code [from, to)}, ordonate după start.
   */
  @Query(
      """
      SELECT r FROM Reservation r
      WHERE r.resource.id = :resourceId AND r.status IN :statuses
        AND r.start < :to AND r.blockedEnd > :from
      ORDER BY r.start
      """)
  List<Reservation> findBlocking(
      @Param("resourceId") Long resourceId,
      @Param("statuses") Collection<ReservationStatus> statuses,
      @Param("from") Instant from,
      @Param("to") Instant to);

  /**
   * Rezervările resursei în stările date care încep după {@code now}, blocate pentru actualizare
   * (ordonate după id, ca două tranzacții să blocheze rândurile în aceeași ordine).
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      SELECT r FROM Reservation r
      WHERE r.resource.id = :resourceId AND r.status IN :statuses AND r.start > :now
      ORDER BY r.id
      """)
  List<Reservation> findFutureForUpdate(
      @Param("resourceId") Long resourceId,
      @Param("statuses") Collection<ReservationStatus> statuses,
      @Param("now") Instant now);

  /**
   * Rezervările în starea dată, fără check-in, care au început cel târziu la {@code startedBefore},
   * cele mai vechi primele. Rândurile se blochează ({@code FOR UPDATE}) până la finalul
   * tranzacției; cele blocate deja de un check-in în curs se sar ({@code SKIP LOCKED}).
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED))
  @Query(
      """
      SELECT r FROM Reservation r
      WHERE r.status = :status AND r.checkInAt IS NULL AND r.start <= :startedBefore
      ORDER BY r.start, r.id
      """)
  List<Reservation> findMissedCheckIns(
      @Param("status") ReservationStatus status,
      @Param("startedBefore") Instant startedBefore,
      Pageable pageable);

  /** Ca {@link #findAll(Specification, Sort)}, pentru rezervările cu id-urile date. */
  @EntityGraph(attributePaths = {"resource.category", "resource.laboratory", "requester"})
  List<Reservation> findWithDetailsByIdIn(Collection<Long> ids);
}
