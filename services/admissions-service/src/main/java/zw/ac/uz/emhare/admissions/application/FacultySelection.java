package zw.ac.uz.emhare.admissions.application;

import jakarta.persistence.criteria.*;
import java.util.*;
import org.hibernate.query.criteria.HibernateCriteriaBuilder;
import org.springframework.data.jpa.domain.Specification;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AcademicReviewRepository;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;

/**
 * A verified, still undecided programme in faculty selection. Every undecided programme on an
 * application is reviewed at once (ADR-0035); paths are captured root first by Academic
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

  /** Apply the same scope when selecting applications and loading their visible preferences. */
  public record Scope(
      CoreCurrentUserProfile profile,
      UUID unit,
      UUID programme,
      List<Integer> ranks,
      String programmeFilter) {
    public Specification<Application> applications() {
      return (root, query, builder) -> {
        if (!central(profile) && units(profile).isEmpty()) return builder.disjunction();
        var reviews = query.subquery(UUID.class);
        var review = reviews.from(AcademicReview.class);
        reviews.select(review.get("application").get("id")).where(visibleReview(builder, review));
        return root.get("id").in(reviews);
      };
    }

    private Predicate visibleReview(CriteriaBuilder builder, Root<AcademicReview> review) {
      var visible = matches(profile, unit, programme, ranks, builder, review);
      if (programmeFilter == null) return visible;
      var choice = review.get("programmeChoice");
      var label =
          builder.concat(
              builder.concat(choice.<String>get("programmeName"), " "),
              choice.<String>get("programmeCode"));
      return builder.and(
          visible, builder.gt(builder.locate(builder.lower(label), programmeFilter), 0));
    }

    public Map<UUID, List<AcademicReview>> reviews(
        AcademicReviewRepository repository, List<UUID> applicationIds) {
      Specification<AcademicReview> visible =
          (review, query, builder) -> {
            review.fetch("programmeChoice");
            query.orderBy(builder.asc(review.get("programmeChoice").get("choiceRank")));
            return builder.and(
                review.get("application").get("id").in(applicationIds),
                visibleReview(builder, review));
          };
      return repository.findAll(visible).stream()
          .collect(
              java.util.stream.Collectors.groupingBy(review -> review.getApplication().getId()));
    }
  }

  public static Specification<Application> current(
      CoreCurrentUserProfile profile, UUID unit, UUID programme) {
    return new Scope(profile, unit, programme, List.of(), null).applications();
  }

  public static Predicate matches(
      CoreCurrentUserProfile profile,
      UUID unit,
      UUID programme,
      CriteriaBuilder builder,
      Root<AcademicReview> review) {
    return matches(profile, unit, programme, List.of(), builder, review);
  }

  public static Predicate matches(
      CoreCurrentUserProfile profile,
      UUID unit,
      UUID programme,
      List<Integer> ranks,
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
    if (!all) conditions.add(within(builder, review, assigned));
    if (unit != null) conditions.add(within(builder, review, List.of(unit)));
    if (programme != null) conditions.add(builder.equal(choice.get("programmeId"), programme));
    if (ranks != null && !ranks.isEmpty()) conditions.add(choice.get("choiceRank").in(ranks));
    return builder.and(conditions);
  }

  /** Parses a comma-separated list of preference ranks such as {@code "1,2"}. */
  public static List<Integer> ranks(String value) {
    if (value == null || value.isBlank()) return List.of();
    var ranks = new java.util.TreeSet<Integer>();
    for (var part : value.split(",")) {
      if (part.isBlank()) continue;
      int rank;
      try {
        rank = Integer.parseInt(part.strip());
      } catch (NumberFormatException invalid) {
        throw new IllegalArgumentException("Choices must be preference numbers.");
      }
      if (rank < 1 || rank > 20)
        throw new IllegalArgumentException("Choices must be between 1 and 20.");
      ranks.add(rank);
    }
    return List.copyOf(ranks);
  }
}
