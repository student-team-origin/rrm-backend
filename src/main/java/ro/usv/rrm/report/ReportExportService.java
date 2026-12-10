package ro.usv.rrm.report;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.librepdf.openpdf.fonts.Liberation;
import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import ro.usv.rrm.report.dto.UsageReportResponse;

/** Scrie aceiași indicatori și aceleași serii ca dashboardul într-un PDF sau registru Excel. */
@Service
public class ReportExportService {

  private static final String TITLE = "ResLab – Raport de utilizare";
  private static final MediaType XLSX =
      MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

  private record Entry(String label, Number value) {}

  private record Section(
      String title, String labelHeading, String valueHeading, List<Entry> rows) {}

  static MediaType contentType(String format) {
    return "pdf".equals(format) ? MediaType.APPLICATION_PDF : XLSX;
  }

  byte[] render(
      String format,
      UsageReportResponse report,
      LocalDate from,
      LocalDate to,
      Long laboratoryId,
      Long grantId,
      Long userId)
      throws IOException {
    List<String> filters = new ArrayList<>();
    filters.add("Perioadă: " + from + " – " + to);
    addFilter(filters, "Laborator", laboratoryId);
    addFilter(filters, "Grant", grantId);
    addFilter(filters, "Utilizator", userId);

    List<Section> sections =
        List.of(
            new Section(
                "Indicatori",
                "Indicator",
                "Valoare",
                List.of(
                    new Entry("Ore rezervate", report.oreRezervate()),
                    new Entry(
                        "Rată de utilizare (%)",
                        BigDecimal.valueOf(report.rataUtilizare()).movePointRight(2)),
                    new Entry("Număr rezervări", report.numarRezervari()),
                    new Entry("Neprezentări", report.neprezentari()))),
            new Section(
                "Ore pe săptămână",
                "Săptămână",
                "Ore",
                report.orePeSaptamana().stream()
                    .map(row -> new Entry(row.saptamana(), row.ore()))
                    .toList()),
            new Section(
                "Distribuție pe laboratoare",
                "Laborator",
                "Pondere (%)",
                report.distributieLaboratoare().stream()
                    .map(row -> new Entry(row.laborator(), row.procent()))
                    .toList()),
            new Section(
                "Top resurse",
                "Resursă",
                "Ore",
                report.topResurse().stream()
                    .map(row -> new Entry(row.resursa(), row.ore()))
                    .toList()));

    return "pdf".equals(format) ? pdf(filters, sections) : spreadsheet(filters, sections);
  }

  private static void addFilter(List<String> filters, String label, Long id) {
    if (id != null) {
      filters.add(label + " (ID): " + id);
    }
  }

  private static byte[] pdf(List<String> filters, List<Section> sections) throws IOException {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    Font text = Liberation.SANS.create();
    Font heading = Liberation.SANS_BOLD.create();
    Document document = new Document();
    try {
      PdfWriter.getInstance(document, output);
      document.addTitle(TITLE);
      document.open();
      document.add(new Paragraph(TITLE, heading));
      for (String line : filters) {
        document.add(new Paragraph(line, text));
      }
      for (Section section : sections) {
        Paragraph title = new Paragraph(section.title(), heading);
        title.setSpacingBefore(12);
        document.add(title);
        if (section.rows().isEmpty()) {
          document.add(new Paragraph("Fără date pentru filtrele selectate.", text));
          continue;
        }
        PdfPTable table = new PdfPTable(new float[] {3, 1});
        table.setWidthPercentage(100);
        table.addCell(new Phrase(section.labelHeading(), heading));
        table.addCell(new Phrase(section.valueHeading(), heading));
        table.setHeaderRows(1);
        for (Entry entry : section.rows()) {
          table.addCell(new Phrase(entry.label(), text));
          table.addCell(new Phrase(entry.value().toString(), text));
        }
        document.add(table);
      }
    } finally {
      document.close();
    }
    return output.toByteArray();
  }

  private static byte[] spreadsheet(List<String> filters, List<Section> sections)
      throws IOException {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    try (XSSFWorkbook workbook = new XSSFWorkbook()) {
      org.apache.poi.ss.usermodel.Font font = workbook.createFont();
      font.setBold(true);
      CellStyle heading = workbook.createCellStyle();
      heading.setFont(font);

      Sheet summary = workbook.createSheet("Filtre");
      summary.setColumnWidth(0, 55 * 256);
      var title = summary.createRow(0).createCell(0);
      title.setCellValue(TITLE);
      title.setCellStyle(heading);
      for (int i = 0; i < filters.size(); i++) {
        summary.createRow(i + 1).createCell(0).setCellValue(filters.get(i));
      }

      for (Section section : sections) {
        Sheet sheet = workbook.createSheet(section.title());
        sheet.setColumnWidth(0, 48 * 256);
        sheet.setColumnWidth(1, 16 * 256);
        sheet.createFreezePane(0, 1);
        var header = sheet.createRow(0);
        var label = header.createCell(0);
        label.setCellValue(section.labelHeading());
        label.setCellStyle(heading);
        var value = header.createCell(1);
        value.setCellValue(section.valueHeading());
        value.setCellStyle(heading);
        int rowIndex = 1;
        for (Entry entry : section.rows()) {
          var row = sheet.createRow(rowIndex++);
          row.createCell(0).setCellValue(entry.label());
          row.createCell(1).setCellValue(entry.value().doubleValue());
        }
      }
      workbook.write(output);
    }
    return output.toByteArray();
  }
}
