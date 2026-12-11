package zw.ac.uz.emhare.studentrecords.api.controller;

import static org.mockito.Mockito.mock;

import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.ReturningStudentReview;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentConversionRequest;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCard;
import zw.ac.uz.emhare.studentrecords.lifecycle.domain.model.StudentLifecycleChangeRequest;
import zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model.RegistrationAmendment;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportRequest;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferRequest;
import zw.ac.uz.emhare.testsupport.registers.CompactRegisterContract;

/**
 * @author Tinashe K
 */
class CompactRegisterContractTest {
  @Test
  void routesKnownRegisterRecordsToTheirServiceProjection() throws Exception {
    EntityManager manager = mock(EntityManager.class);
    CompactRegisterContract.verify(
        new CompactRegisterController(manager),
        manager,
        "/api/student-records/compact-records",
        Map.ofEntries(
            Map.entry("student-identity-cards", StudentIdentityCard.class),
            Map.entry("students", StudentProfile.class),
            Map.entry("student-enrolments", StudentProgrammeEnrolment.class),
            Map.entry("student-lifecycle-requests", StudentLifecycleChangeRequest.class),
            Map.entry("student-conversions", StudentConversionRequest.class),
            Map.entry("returning-student-reviews", ReturningStudentReview.class),
            Map.entry("student-registrations", RegistrationSession.class),
            Map.entry("registered-modules", RegistrationModule.class),
            Map.entry("registration-windows", RegistrationWindow.class),
            Map.entry("registration-overrides", RegistrationOverride.class),
            Map.entry("registration-amendments", RegistrationAmendment.class),
            Map.entry("programme-transfers", ProgrammeTransferRequest.class),
            Map.entry("programme-transfer-decisions", ProgrammeTransferDecision.class),
            Map.entry("registration-report-requests", RegistrationReportRequest.class)));
  }
}
