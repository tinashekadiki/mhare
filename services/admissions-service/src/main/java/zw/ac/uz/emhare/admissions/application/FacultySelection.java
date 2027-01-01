package zw.ac.uz.emhare.admissions.application;

import jakarta.persistence.criteria.*;
import java.util.*;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.springframework.data.jpa.domain.Specification;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;

/**
 * One verified, still undecided preference. Paths are captured root first by Academic
 * Setup. @author Tinashe K
 */
public final class FacultySelection {
  private FacultySelection() {}

  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String RECOMMEND = "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND";

  public static boolean central(CoreCurrentUserProfile profile) {
    if (profile.user() == null || !"ACTIVE".equals(profile.user().status())) return false;
    return profile.hasSystemWideAdmissionsAccess()
        || (profile.hasCapability("ADMISSIONS_APPLICATION_REVIEW")
            && profile.academicUnitScopes("ADMISSIONS_APPLICATION_REVIEW").isEmpty())
        || (profile.hasCapability("ADMISSIONS_CASE_READ")
            && units(profile).isEmpty()
            && profile.academicUnitScopes("ADMISSIONS_CASE_READ").isEmpty());
  }

  static List<UUID> units(CoreCurrentUserProfile profile) {
    if (profile.user() == null || !"ACTIVE".equals(profile.user().status())) return List.of();
    return profile.academicUnitScopes(RECOMMEND);
  }

  public record Unit(UUID id, String code, String name) {}

  public static List<Unit> path(AcademicReview review) {
    return path(
        review.getHierarchyPathJson(),
        new Unit(
            review.getRecommendationAcademicUnitId(),
            review.getRecommendationAcademicUnitCode(),
            review.getRecommendationAcademicUnitName()));
  }

  public static List<Unit> path(String json, Unit root) {
    var units = new ArrayList<Unit>();
    for (var node : JSON.readTree(json)) {
      units.add(
          new Unit(
              UUID.fromString(node.path("id").asString()),
              node.path("code").asString(),
              node.path("name").asString()));
    }
    if (units.isEmpty()) units.add(root);
    return units;
  }

  static boolean mayRecommend(CoreCurrentUserProfile profile, AcademicReview review) {
    if (profile == null) return false;
    if (profile.canReviewAcademicUnit(review.getRecommendationAcademicUnitId())) return true;
    if (units(profile).isEmpty()) return false;
    return path(review).stream().anyMatch(unit -> profile.canReviewAcademicUnit(unit.id()));
  }

  static boolean priorRejections(
      AcademicReview review,
      zw.ac.uz.emhare.admissions.infrastructure.persistence.ProgrammeChoiceDecisionRepository
          decisions) {
    if (review.getChoiceRank() <= 1) return true;
    // ADR-0034: an Admissions assignment is itself the routing decision and supersedes all
    // undecided applicant preferences, so earlier ranks need no recorded rejection.
    if (review.getProgrammeChoice().getChoiceSource()
        == ProgrammeChoiceSource.ADMISSIONS_REASSIGNMENT) return true;
    return decisions
            .findAllByApplicationIdAndDeletedAtIsNullOrderByDecidedAtDesc(
                review.getApplication().getId())
            .stream()
            .filter(d -> d.getDecision() == DecisionOutcome.REJECT)
            .map(ProgrammeChoiceDecision::getProgrammeChoice)
            .filter(
                choice ->
                    choice.getChoiceSource() == ProgrammeChoiceSource.APPLICANT_CHOICE
                        && choice.getChoiceStatus() == ProgrammeChoiceStatus.REJECTED
                        && choice.getChoiceRank() < review.getChoiceRank())
            .count()
        == review.getChoiceRank() - 1;
  }

  static Predicate within(CriteriaBuilder builder, Path<AcademicReview> review, List<UUID> units) {
    var predicates = new ArrayList<Predicate>();
    predicates.add(review.get("recommendationAcademicUnitId").in(units));
    for (UUID id : units) {
      predicates.add(
          builder.isTrue(
              ((HibernateCriteriaBuilder) builder)
                  .sql(
                      "(? @> cast(? as jsonb))",
                      Boolean.class,
                      review.get("hierarchyPathJson"),
                      builder.literal("[{\"id\":\"" + id + "\"}]"))));
    }
    return builder.or(predicates);
  }

  static Predicate preference(CriteriaBuilder builder, Path<AcademicReview> review) {
    // A recorded final rejection is required for every earlier rank. A recommendation alone is
    // insufficient.
    return builder.isTrue(
        ((HibernateCriteriaBuilder) builder)
            .sql(
                """
((select count(*) from application_programme_choices previous
 join programme_choice_decisions d on d.programme_choice_id=previous.id
  and d.deleted_at is null and d.decision='REJECT'
 where previous.application_id=? and previous.deleted_at is null
  and previous.choice_source='APPLICANT_CHOICE' and previous.choice_status='REJECTED'
  and previous.choice_rank < ?) = ? - 1)
""",
                Boolean.class,
                review.get("application").get("id"),
                review.get("choiceRank"),
                review.get("choiceRank")));
  }

  /**
   * The review's choice is the application's current route: an applicant preference whose earlier
   * ranks were finally rejected, or an Admissions assignment (ADR-0034).
   */
  static Predicate routed(CriteriaBuilder builder, Path<AcademicReview> review) {
    var source = review.get("programmeChoice").get("choiceSource");
    return builder.or(
        builder.and(
            builder.equal(source, ProgrammeChoiceSource.APPLICANT_CHOICE),
            preference(builder, review)),
        builder.equal(source, ProgrammeChoiceSource.ADMISSIONS_REASSIGNMENT));
  }

  public static Specification<Application> current(
      CoreCurrentUserProfile profile, UUID unit, UUID programme) {
    var assigned = units(profile);
    boolean all = central(profile);
    return (root, query, builder) -> {
      if (!all && assigned.isEmpty()) return builder.disjunction();
      var reviews = query.subquery(UUID.class);
      var review = reviews.from(AcademicReview.class);
      reviews
          .select(review.get("application").get("id"))
          .where(matches(profile, unit, programme, builder, review));
      return builder.and(
          builder.equal(root.get("status"), ApplicationStatus.UNDER_ACADEMIC_REVIEW),
          root.get("id").in(reviews));
    };
  }

  public static Predicate matches(
      CoreCurrentUserProfile profile,
      UUID unit,
      UUID programme,
      CriteriaBuilder builder,
      Root<AcademicReview> review) {
    var assigned = units(profile);
    boolean all = central(profile);
    if (!all && assigned.isEmpty()) return builder.disjunction();
    var choice = review.get("programmeChoice");
    var conditions = new ArrayList<Predicate>();
    conditions.add(
        builder.equal(
            review.get("application").get("status"), ApplicationStatus.UNDER_ACADEMIC_REVIEW));
    conditions.add(builder.isNull(review.get("deletedAt")));
    conditions.add(
        builder.equal(choice.get("choiceStatus"), ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW));
    conditions.add(
        review
            .get("status")
            .in(
                AcademicReviewStatus.OPEN,
                AcademicReviewStatus.RETURNED,
                AcademicReviewStatus.CLAIMED,
                AcademicReviewStatus.RECOMMENDED));
    conditions.add(routed(builder, review));
    if (!all) conditions.add(within(builder, review, assigned));
    if (unit != null) conditions.add(within(builder, review, List.of(unit)));
    if (programme != null) conditions.add(builder.equal(choice.get("programmeId"), programme));
    return builder.and(conditions);
  }
}
