package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.domain.model.AcademicReview;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.*;

/**
 * @author Tinashe K
 */
class AdmissionDecisionScopeTest {
  private static final String DECIDE = "ADMISSIONS_DECISION_MAKE";
  private final UUID actor = UUID.randomUUID();
  private final UUID unit = UUID.randomUUID();
  private final CoreUserSummary active = user(actor, "ACTIVE");

  private CoreUserSummary user(UUID id, String status) {
    return new CoreUserSummary(id, id, "staff", "staff@example.test", "Staff", status);
  }

  private AdmissionDecisionScope scope(
      CoreUserSummary user, List<AuthorizationGrantSummary> grants) {
    var access = new AuthorizationAccessSummary(actor, grants, List.of(), 1);
    return AdmissionDecisionScope.forProfile(
        new CoreCurrentUserProfile(user, List.of(), List.of(), List.of(DECIDE), true, access));
  }

  private AuthorizationGrantSummary grant(String code, String type, UUID id) {
    return new AuthorizationGrantSummary(UUID.randomUUID(), "STAFF", code, type, id);
  }

  @Test
  void requiresActiveIdentityAndValidDecisionScope() {
    var grants = List.of(grant(DECIDE, "INSTITUTION", null));
    var denied = new AdmissionDecisionScope(false, List.of());
    assertThat(scope(null, grants)).isEqualTo(denied);
    assertThat(scope(user(null, "ACTIVE"), grants)).isEqualTo(denied);
    assertThat(scope(user(actor, "DISABLED"), grants)).isEqualTo(denied);
    assertThat(scope(active, List.of(grant(DECIDE, "ACADEMIC_UNIT", null)))).isEqualTo(denied);
    assertThat(scope(active, List.of(grant(DECIDE, "SELF", actor)))).isEqualTo(denied);
    assertThat(scope(active, grants).institution()).isTrue();
    assertThat(scope(active, null)).isEqualTo(denied);
  }

  @Test
  void honoursHierarchyAndSeparateInstitutionGrantWithoutBorrowingRecommendationScopes() {
    var review = mock(AcademicReview.class);
    when(review.getRecommendationAcademicUnitId()).thenReturn(UUID.randomUUID());
    when(review.getHierarchyPathJson())
        .thenReturn("[{\"id\":\"" + unit + "\",\"code\":\"SCI\",\"name\":\"Science\"}]");
    var own = grant(DECIDE, "ACADEMIC_UNIT", unit);
    var other = grant(DECIDE, "ACADEMIC_UNIT", UUID.randomUUID());
    var recommend = grant("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND", "ACADEMIC_UNIT", unit);
    assertThat(scope(active, List.of(own)).allows(review)).isTrue();
    assertThat(scope(active, List.of(other, recommend)).allows(review)).isFalse();
    assertThat(scope(active, List.of(other, grant(DECIDE, "INSTITUTION", null))).allows(review))
        .isTrue();
  }
}
