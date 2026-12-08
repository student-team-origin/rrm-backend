package ro.usv.rrm.resource;

import jakarta.persistence.criteria.Predicate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;
import ro.usv.rrm.reservation.Reservation;
import ro.usv.rrm.reservation.ReservationStatus;

/** Criteriile de căutare în catalogul de resurse, construite din {@link ResourceFilter}. */
final class ResourceSpecifications {

  private static final char LIKE_ESCAPE = '\\';

  private static final ZoneId CATALOG_ZONE = ZoneId.of("Europe/Bucharest");

  private ResourceSpecifications() {}

  static Specification<Resource> matching(ResourceFilter filter) {
    return (root, query, cb) -> {
      List<Predicate> predicates = new ArrayList<>();
      if (filter.q() != null && !filter.q().isBlank()) {
        String pattern = "%" + escapeLike(filter.q().trim().toLowerCase(Locale.ROOT)) + "%";
        predicates.add(
            cb.or(
                cb.like(cb.lower(root.get("name")), pattern, LIKE_ESCAPE),
                cb.like(cb.lower(root.get("specifications")), pattern, LIKE_ESCAPE)));
      }
      if (filter.categoryId() != null) {
        predicates.add(cb.equal(root.get("category").get("id"), filter.categoryId()));
      }
      if (filter.laboratoryId() != null) {
        predicates.add(cb.equal(root.get("laboratory").get("id"), filter.laboratoryId()));
      }
      if (filter.status() != null) {
        predicates.add(cb.equal(root.get("status"), filter.status()));
      }
      if (filter.availableOn() != null) {
        var from = filter.availableOn().atStartOfDay(CATALOG_ZONE).toInstant();
        var to = filter.availableOn().plusDays(1).atStartOfDay(CATALOG_ZONE).toInstant();
        var occupied = query.subquery(Integer.class);
        var reservation = occupied.from(Reservation.class);
        occupied
            .select(cb.literal(1))
            .where(
                cb.equal(reservation.get("resource"), root),
                reservation.get("status").in(ReservationStatus.BLOCKING),
                cb.lessThan(reservation.get("start"), to),
                cb.greaterThan(reservation.get("blockedEnd"), from));
        predicates.add(cb.equal(root.get("status"), ResourceStatus.ACTIVE));
        predicates.add(cb.not(cb.exists(occupied)));
      }
      return cb.and(predicates.toArray(Predicate[]::new));
    };
  }

  /** Caracterele {@code %} și {@code _} din textul căutat se tratează literal, nu ca wildcard. */
  private static String escapeLike(String text) {
    return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
  }
}
