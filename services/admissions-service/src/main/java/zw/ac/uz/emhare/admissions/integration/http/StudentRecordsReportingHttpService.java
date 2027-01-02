package zw.ac.uz.emhare.admissions.integration.http;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.web.service.annotation.HttpExchange;

/** Consumer-owned Student Records reporting contract. @author Tinashe K */
@HttpExchange(accept = "application/json")
public interface StudentRecordsReportingHttpService {
  record Eligibility(boolean eligible) {}

  @org.springframework.web.service.annotation.GetExchange("/api/student-records/me/further-study")
  Eligibility furtherStudy(
      @org.springframework.web.bind.annotation.RequestHeader("Authorization") String authorization);

  @org.springframework.web.service.annotation.PostExchange(
      "/api/student-records/reporting/admissions-registration-outcomes/verify-correction")
  zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence.Verification
      verifyAdmissionCorrection(
          @org.springframework.web.bind.annotation.RequestBody
              zw.ac.uz.emhare.common.admissions.AdmissionCorrectionEvidence evidence);

  @org.springframework.web.service.annotation.PostExchange(
      "/api/student-records/reporting/admissions-registration-outcomes/by-application")
  List<RegistrationOutcome> getAdmissionsRegistrationOutcomes(
      @org.springframework.web.bind.annotation.RequestBody List<UUID> ids);

  record RegistrationOutcome(
      UUID sourceApplicationId,
      UUID sourceOfferId,
      UUID studentId,
      String studentNumber,
      UUID programmeId,
      String programmeCode,
      String programmeName,
      UUID intakeId,
      String registrationStatus,
      Instant registrationConfirmedAt) {}
}
