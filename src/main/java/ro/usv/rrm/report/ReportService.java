package ro.usv.rrm.report;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.report.dto.UsageReportResponse;
import ro.usv.rrm.report.dto.UsageReportResponse.LaboratoryShare;
import ro.usv.rrm.report.dto.UsageReportResponse.ResourceHours;
import ro.usv.rrm.report.dto.UsageReportResponse.WeekHours;

/** Statisticile de utilizare pentru dashboard-ul de rapoarte (TO-48). */
@Service
@RequiredArgsConstructor
public class ReportService {

  /** Zilele din filtru sunt în fusul orar al universității, ca în restul aplicației. */
  private static final ZoneId ZONE = ZoneId.of("Europe/Bucharest");

  private static final long MAX_DAYS = 366;
  private static final int TOP_RESOURCES = 5;

  /** Rezervările care au fost folosite efectiv (s-a făcut check-in). */
  private static final Set<String> USED = Set.of("Activa", "Finalizata");

  private static final String NO_SHOW = "AnulataAutomat";

  private final ReportRepository reportRepository;

  /**
   * Calculează statisticile pentru rezervările care încep între {@code from} și {@code to}
   * (inclusiv), cu filtrele opționale date.
   *
   * @throws ApiException 400 {@code INTERVAL_INVALID} dacă {@code to} e înainte de {@code from} sau
   *     perioada are mai mult de un an
   */
  @Transactional(readOnly = true)
  public UsageReportResponse usage(
      LocalDate from, LocalDate to, Long laboratoryId, Long grantId, Long userId) {
    if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
      throw ApiException.badRequest(
          "INTERVAL_INVALID", "Perioada trebuie să fie validă și de cel mult un an.");
    }
    List<UsageRow> rows =
        reportRepository.usage(
            from.atStartOfDay(ZONE).toInstant(),
            to.plusDays(1).atStartOfDay(ZONE).toInstant(),
            laboratoryId,
            grantId,
            userId);

    BigDecimal reservedHours = sum(rows);
    BigDecimal usedHours = sum(rows.stream().filter(row -> USED.contains(row.status())).toList());
    long reservations = rows.stream().mapToLong(UsageRow::count).sum();
    long noShows =
        rows.stream().filter(row -> NO_SHOW.equals(row.status())).mapToLong(UsageRow::count).sum();

    return new UsageReportResponse(
        reservedHours,
        reservedHours.signum() == 0
            ? 0
            : usedHours.divide(reservedHours, 2, RoundingMode.HALF_UP).doubleValue(),
        reservations,
        noShows,
        hoursBy(rows, UsageRow::week).entrySet().stream()
            .map(e -> new WeekHours(e.getKey(), e.getValue()))
            .toList(),
        hoursBy(rows, UsageRow::laboratory).entrySet().stream()
            .map(e -> new LaboratoryShare(e.getKey(), percent(e.getValue(), reservedHours)))
            .sorted(Comparator.comparing(LaboratoryShare::procent).reversed())
            .toList(),
        hoursBy(rows, UsageRow::resource).entrySet().stream()
            .map(e -> new ResourceHours(e.getKey(), e.getValue()))
            .sorted(
                Comparator.comparing(ResourceHours::ore)
                    .reversed()
                    .thenComparing(ResourceHours::resursa))
            .limit(TOP_RESOURCES)
            .toList());
  }

  /** Orele grupate după cheia dată, ordonate după cheie (săptămânile ies în ordine). */
  private static Map<String, BigDecimal> hoursBy(
      List<UsageRow> rows, Function<UsageRow, String> key) {
    return rows.stream()
        .collect(
            Collectors.groupingBy(
                key,
                TreeMap::new,
                Collectors.reducing(BigDecimal.ZERO, UsageRow::hours, BigDecimal::add)));
  }

  private static BigDecimal sum(List<UsageRow> rows) {
    return rows.stream().map(UsageRow::hours).reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private static BigDecimal percent(BigDecimal part, BigDecimal total) {
    return part.multiply(BigDecimal.valueOf(100)).divide(total, 1, RoundingMode.HALF_UP);
  }
}
