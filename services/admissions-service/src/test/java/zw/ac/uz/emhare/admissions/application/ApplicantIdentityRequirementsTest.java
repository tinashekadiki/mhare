package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.ApplicationDocumentRegister;
import zw.ac.uz.emhare.admissions.application.AdmissionsDocumentViews.ApplicationDocumentRequirementState;
import zw.ac.uz.emhare.admissions.domain.model.Applicant;
import zw.ac.uz.emhare.admissions.domain.model.Application;

/**
 * @author Tinashe K
 */
class ApplicantIdentityRequirementsTest {
  @Test
  void usesOnlyRequiredDocumentScopesForMatureEntry() {
    var applicant = mock(Applicant.class);
    when(applicant.getApplicantCategoryCode()).thenReturn("MATURE_ENTRY");
    var application = mock(Application.class);
    when(application.getApplicant()).thenReturn(applicant);
    var documents = mock(ApplicationDocumentRegister.class);
    var passport = mock(ApplicationDocumentRequirementState.class);
    var nationalId = mock(ApplicationDocumentRequirementState.class);
    when(passport.requirementCode()).thenReturn("PASSPORT");
    when(nationalId.requirementCode()).thenReturn("NATIONAL_ID");
    when(documents.requirements()).thenReturn(List.of(passport, nationalId));
    assertThat(ApplicantProfileAssembler.profile(application, documents).missingRequiredFields())
        .contains("National ID or passport number");
    when(applicant.getPassportNumber()).thenReturn("P000001");
    assertThat(ApplicantProfileAssembler.profile(application, documents).missingRequiredFields())
        .doesNotContain("National ID or passport number", "National ID number");
    when(nationalId.required()).thenReturn(true);
    assertThat(ApplicantProfileAssembler.profile(application, documents).missingRequiredFields())
        .contains("National ID number");
    when(passport.required()).thenReturn(true);
    when(applicant.getPassportNumber()).thenReturn(null);
    assertThat(ApplicantProfileAssembler.profile(application, documents).missingRequiredFields())
        .contains("National ID number", "Passport number");
    when(nationalId.required()).thenReturn(false);
    assertThat(ApplicantProfileAssembler.profile(application, documents).missingRequiredFields())
        .contains("Passport number")
        .doesNotContain("National ID number");
  }
}
