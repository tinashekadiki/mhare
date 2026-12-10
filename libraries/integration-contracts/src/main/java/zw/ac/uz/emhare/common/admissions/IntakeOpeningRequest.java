package zw.ac.uz.emhare.common.admissions;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Academic Setup's intake targets sent to Admissions for a read-only readiness check. @author
 * Tinashe K
 */
public record IntakeOpeningRequest(Instant effectiveAt, List<ProgrammeTarget> programmes) {
  public record ProgrammeTarget(
      UUID programmeId, String programmeCode, UUID levelId, String levelCode) {}
}
