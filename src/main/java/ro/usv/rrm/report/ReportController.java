package ro.usv.rrm.report;

import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.usv.rrm.report.dto.UsageReportResponse;

/** Rapoartele (tag-ul {@code Rapoarte} din contract). */
@RestController
@RequestMapping("/reports")
@RequiredArgsConstructor
public class ReportController {

  private final ReportService reportService;

  @GetMapping("/usage")
  @PreAuthorize("@reportAccess.canView(#grantId, #laboratorId, #utilizatorId)")
  public UsageReportResponse usage(
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) Long laboratorId,
      @RequestParam(required = false) Long grantId,
      @RequestParam(required = false) Long utilizatorId) {
    return reportService.usage(from, to, laboratorId, grantId, utilizatorId);
  }
}
