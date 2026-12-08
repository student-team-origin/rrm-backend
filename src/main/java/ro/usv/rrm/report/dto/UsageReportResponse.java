package ro.usv.rrm.report.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Statisticile de utilizare (schema {@code RaportUtilizare} din contract).
 *
 * @param oreRezervate orele rezervărilor aprobate, active, finalizate sau anulate automat
 * @param rataUtilizare orele folosite (cu check-in) împărțite la orele rezervate, între 0 și 1
 * @param numarRezervari numărul acestor rezervări
 * @param neprezentari rezervările anulate automat pentru că nu s-a făcut check-in
 * @param orePeSaptamana orele rezervate pe fiecare săptămână ISO
 * @param distributieLaboratoare procentul de ore pe fiecare laborator
 * @param topResurse cele mai folosite 5 resurse, după ore
 */
public record UsageReportResponse(
    BigDecimal oreRezervate,
    double rataUtilizare,
    long numarRezervari,
    long neprezentari,
    List<WeekHours> orePeSaptamana,
    List<LaboratoryShare> distributieLaboratoare,
    List<ResourceHours> topResurse) {

  /** Orele dintr-o săptămână, de forma {@code 2026-W44}. */
  public record WeekHours(String saptamana, BigDecimal ore) {}

  /** Procentul de ore al unui laborator din total. */
  public record LaboratoryShare(String laborator, BigDecimal procent) {}

  /** Orele rezervate pe o resursă. */
  public record ResourceHours(String resursa, BigDecimal ore) {}
}
