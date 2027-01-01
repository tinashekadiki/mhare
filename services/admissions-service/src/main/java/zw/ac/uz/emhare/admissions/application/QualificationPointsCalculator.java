package zw.ac.uz.emhare.admissions.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantQualificationResult;
import zw.ac.uz.emhare.admissions.domain.model.ApplicantQualificationSitting;
import zw.ac.uz.emhare.admissions.domain.model.GradingScaleValue;
import zw.ac.uz.emhare.admissions.domain.model.QualificationLevel;

/**
 * Implements FR-SEL-015 and the A-Level-only points clause of FR-SEL-003: only passing subject
 * results under the applicable grading scale are considered, and only A Level results contribute to
 * total points.
 *
 * @author Tinashe K
 */
public final class QualificationPointsCalculator {

  private static final Comparator<ApplicantQualificationResult> NEWEST_RECORDED_FIRST =
      Comparator.comparing(
              ApplicantQualificationResult::getCreatedAt,
              Comparator.nullsLast(Comparator.reverseOrder()))
          .thenComparing(
              ApplicantQualificationResult::getId, Comparator.nullsLast(Comparator.reverseOrder()));

  private QualificationPointsCalculator() {}

  public static EligibilitySnapshot compute(
      List<ApplicantQualificationResult> results, GradingScaleResolver resolver) {
    List<ConsideredResult> considered = new ArrayList<>();
    List<ExcludedResult> excluded = new ArrayList<>();

    Set<String> seenALevelSubjects = new HashSet<>();
    for (ApplicantQualificationResult result :
        results.stream().sorted(NEWEST_RECORDED_FIRST).toList()) {
      ApplicantQualificationSitting sitting = result.getQualificationSitting();
      if (sitting.getLevel() == QualificationLevel.A_LEVEL
          && result.getSubject() != null
          && !seenALevelSubjects.add(result.getSubject().getCode())) {
        excluded.add(new ExcludedResult(result, ExclusionReason.SUPERSEDED_ATTEMPT));
        continue;
      }
      Optional<GradingScaleValue> gradingScaleValue = resolver.resolve(sitting, result.getGrade());
      if (gradingScaleValue.isEmpty()) {
        excluded.add(new ExcludedResult(result, ExclusionReason.UNGRADED));
        continue;
      }
      GradingScaleValue value = gradingScaleValue.get();
      if (!value.isPass()) {
        excluded.add(new ExcludedResult(result, ExclusionReason.FAILED));
        continue;
      }
      considered.add(new ConsideredResult(result, value));
    }
    BigDecimal totalPoints =
        bestThree(considered).stream()
            .map(item -> item.gradingScaleValue().getPoints())
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    return new EligibilitySnapshot(totalPoints, considered, excluded);
  }

  static List<ConsideredResult> bestThree(List<ConsideredResult> considered) {
    return considered.stream()
        .filter(
            item ->
                item.result().getQualificationSitting().getLevel() == QualificationLevel.A_LEVEL)
        .filter(item -> item.gradingScaleValue().getPoints() != null)
        .sorted(
            Comparator.comparing((ConsideredResult item) -> item.gradingScaleValue().getPoints())
                .reversed())
        .limit(3)
        .toList();
  }

  @FunctionalInterface
  public interface GradingScaleResolver {
    Optional<GradingScaleValue> resolve(ApplicantQualificationSitting sitting, String grade);
  }

  public enum ExclusionReason {
    FAILED("Grade does not pass"),
    UNGRADED("Grade has no applicable points"),
    SUPERSEDED_ATTEMPT("A later recorded attempt counts for this subject");

    private final String description;

    ExclusionReason(String description) {
      this.description = description;
    }

    public String description() {
      return description;
    }
  }

  public record ConsideredResult(
      ApplicantQualificationResult result, GradingScaleValue gradingScaleValue) {}

  public record ExcludedResult(ApplicantQualificationResult result, ExclusionReason reason) {}

  public record EligibilitySnapshot(
      BigDecimal totalPoints,
      List<ConsideredResult> consideredResults,
      List<ExcludedResult> excludedResults) {}
}
