package zw.ac.uz.emhare.admissions.domain.model;

/**
 * Audited programme routing: the ADR-0020 post-rejection search, ADR-0034 Admissions assignment and
 * rejection reversal. @author Tinashe K
 */
public enum ProgrammeReassignmentOutcome {
  LOWER_PREFERENCE,
  INSTITUTION_ALTERNATIVE,
  APPLICATION_REJECTED,
  ADMISSIONS_ASSIGNMENT,
  REJECTION_REVERSED
}
