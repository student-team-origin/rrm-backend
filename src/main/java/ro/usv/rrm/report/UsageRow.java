package ro.usv.rrm.report;

import java.math.BigDecimal;

/** Orele și numărul de rezervări pentru o combinație resursă – laborator – săptămână – stare. */
record UsageRow(
    String resource, String laboratory, String week, String status, BigDecimal hours, long count) {}
