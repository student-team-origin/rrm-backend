package ro.usv.rrm.report;

import java.io.IOException;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.usv.rrm.common.error.ApiException;
import ro.usv.rrm.report.dto.UsageReportResponse;

/** Rapoartele (tag-ul {@code Rapoarte} din contract). */
@RestController
@RequestMapping("/reports")
@RequiredArgsConstructor
public class ReportController {

  private final ReportService reportService;
  private final ReportExportService exportService;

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

  @GetMapping("/export")
  @PreAuthorize("@reportAccess.canView(#grantId, #laboratorId, #utilizatorId)")
  public ResponseEntity<byte[]> export(
      @RequestParam String format,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(required = false) Long laboratorId,
      @RequestParam(required = false) Long grantId,
      @RequestParam(required = false) Long utilizatorId)
      throws IOException {
    if (!"pdf".equals(format) && !"xlsx".equals(format)) {
      throw ApiException.badRequest("FORMAT_INVALID", "Alege formatul pdf sau xlsx.");
    }
    UsageReportResponse report = reportService.usage(from, to, laboratorId, grantId, utilizatorId);
    byte[] file =
        exportService.render(format, report, from, to, laboratorId, grantId, utilizatorId);
    return ResponseEntity.ok()
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename("raport-utilizare-" + from + "_" + to + "." + format)
                .build()
                .toString())
        .cacheControl(CacheControl.noStore())
        .contentType(ReportExportService.contentType(format))
        .body(file);
  }
}
