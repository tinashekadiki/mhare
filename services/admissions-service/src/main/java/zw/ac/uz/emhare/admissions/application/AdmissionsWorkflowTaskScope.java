package zw.ac.uz.emhare.admissions.application;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;

/** Actionable Admissions work, filtered before database pagination. @author Tinashe K */
final class AdmissionsWorkflowTaskScope {
  private AdmissionsWorkflowTaskScope() {}

  static Specification<Application> forProfile(CoreCurrentUserProfile profile) {
    return (application, query, builder) -> {
      if (profile == null
          || profile.user() == null
          || profile.user().id() == null
          || !"ACTIVE".equals(profile.user().status())) return builder.disjunction();
      boolean allUnits = profile.hasSystemWideAdmissionsAccess();
      var assignedUnits = profile.academicUnitScopes("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND");
      var tasks = new ArrayList<jakarta.persistence.criteria.Predicate>();
      if (profile.hasEffectivePermission("ADMISSIONS_APPLICATION_WITHDRAW")
          || profile.hasEffectivePermission("ADMISSIONS_DECISION_CORRECTION_APPROVE")
          || profile.hasEffectivePermission("ADMISSIONS_CHOICE_CHANGE_DECIDE")) {
        var scope =
            profile.hasEffectivePermission("ADMISSIONS_CASE_READ")
                    || profile.hasEffectivePermission("ADMISSIONS_APPLICATION_REVIEW")
                ? builder.conjunction()
                : profile.hasEffectivePermission("ADMISSIONS_RESEARCH_CASE_READ")
                    ? builder.isTrue(application.get("researchCase"))
                    : builder.disjunction();
        if (profile.hasEffectivePermission("ADMISSIONS_DECISION_CORRECTION_APPROVE")) {
          var pendingCorrections = query.subquery(UUID.class);
          var correction = pendingCorrections.from(AdmissionDecisionCorrection.class);
          pendingCorrections
              .select(correction.get("applicationId"))
              .where(
                  builder.equal(correction.get("state"), "PENDING"),
                  builder.isNull(correction.get("deletedAt")));
          tasks.add(builder.and(scope, application.get("id").in(pendingCorrections)));
        }
        if (profile.hasEffectivePermission("ADMISSIONS_CHOICE_CHANGE_DECIDE")) {
          var pending = query.subquery(UUID.class);
          var change = pending.from(ApplicationChoiceChange.class);
          pending
              .select(change.get("applicationId"))
              .where(
                  builder.equal(change.get("outcome"), "PENDING"),
                  builder.isNull(change.get("deletedAt")));
          tasks.add(builder.and(scope, application.get("id").in(pending)));
        }
        if (profile.hasEffectivePermission("ADMISSIONS_APPLICATION_WITHDRAW"))
          tasks.add(
              builder.and(
                  scope,
                  builder.isNotNull(application.get("withdrawalRequestedAt")),
                  builder.not(
                      application
                          .get("status")
                          .in(ApplicationStatus.CONVERTED, ApplicationStatus.WITHDRAWN))));
      }
      if (profile.hasEffectivePermission("ADMISSIONS_APPLICATION_REVIEW")) {
        tasks.add(
            builder.and(
                builder.isNotNull(application.get("submittedAt")),
                application
                    .get("status")
                    .in(
                        List.of(
                            ApplicationStatus.SUBMITTED,
                            ApplicationStatus.PAYMENT_PENDING,
                            ApplicationStatus.INCOMPLETE,
                            ApplicationStatus.UNDER_REVIEW,
                            ApplicationStatus.ELIGIBLE,
                            ApplicationStatus.NOT_ELIGIBLE))));
      }
      if (allUnits
          || (profile.hasEffectivePermission("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND")
              && !assignedUnits.isEmpty())) {
        var reviews = query.subquery(UUID.class);
        var review = reviews.from(AcademicReview.class);
        reviews
            .select(review.get("application").get("id"))
            .where(
                builder.isNull(review.get("deletedAt")),
                allUnits
                    ? builder.isNotNull(review.get("recommendationAcademicUnitId"))
                    : FacultySelection.within(builder, review, assignedUnits),
                builder.equal(
                    review.get("programmeChoice").get("choiceStatus"),
                    ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW),
                builder.or(
                    review
                        .get("status")
                        .in(List.of(AcademicReviewStatus.OPEN, AcademicReviewStatus.RETURNED)),
                    builder.and(
                        builder.equal(review.get("status"), AcademicReviewStatus.CLAIMED),
                        builder.equal(review.get("claimedByUserId"), profile.user().id()))));
        tasks.add(
            builder.and(
                builder.equal(application.get("status"), ApplicationStatus.UNDER_ACADEMIC_REVIEW),
                application.get("id").in(reviews)));
      }
      var decisions = AdmissionDecisionScope.forProfile(profile);
      if (decisions.institution() || !decisions.units().isEmpty()) {
        var recommendations = query.subquery(UUID.class);
        var recommendation = recommendations.from(AcademicRecommendation.class);
        var review = recommendation.<AcademicReview>get("academicReview");
        recommendations
            .select(review.get("application").get("id"))
            .where(
                builder.isNull(recommendation.get("deletedAt")),
                decisions.institution()
                    ? builder.conjunction()
                    : FacultySelection.within(builder, review, decisions.units()),
                builder.isNull(review.get("deletedAt")),
                builder.equal(
                    recommendation.get("reviewStatus"), AcademicRecommendationReviewStatus.PENDING),
                builder.equal(review.get("status"), AcademicReviewStatus.RECOMMENDED),
                builder.equal(
                    review.get("programmeChoice").get("choiceStatus"),
                    ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW));
        tasks.add(
            builder.and(
                builder.equal(application.get("status"), ApplicationStatus.UNDER_ACADEMIC_REVIEW),
                application.get("id").in(recommendations)));
      }
      return builder.and(
          builder.isNull(application.get("deletedAt")),
          builder.or(tasks.toArray(jakarta.persistence.criteria.Predicate[]::new)));
    };
  }
}
