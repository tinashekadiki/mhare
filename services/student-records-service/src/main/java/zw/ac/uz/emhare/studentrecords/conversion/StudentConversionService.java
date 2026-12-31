package zw.ac.uz.emhare.studentrecords.conversion;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.admissions.OfferRegistration;
import zw.ac.uz.emhare.common.messaging.AcceptedOfferReadyForConversionEvent;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.ProgrammeEnrolmentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentConversionRequest;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentEntryOptionPreference;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatusEvent;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentConversionRequestRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentEntryOptionPreferenceRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentStatusEventRepository;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;

/**
 * @author Tinashe K
 */
@Service
public class StudentConversionService {
  private final StudentProfileRepository studentRepository;
  private final StudentProgrammeEnrolmentRepository enrolmentRepository;
  private final StudentConversionRequestRepository conversionRepository;
  private final StudentStatusEventRepository statusEventRepository;
  private final StudentRecordsIntegrationOutboxService outboxService;
  private final StudentNumberReservations numberReservations;
  private final Clock clock;
  private final StudentEntryOptionPreferenceRepository entryOptionPreferenceRepository;

  @org.springframework.beans.factory.annotation.Autowired
  public StudentConversionService(
      StudentProfileRepository studentRepository,
      StudentProgrammeEnrolmentRepository enrolmentRepository,
      StudentConversionRequestRepository conversionRepository,
      StudentStatusEventRepository statusEventRepository,
      StudentRecordsIntegrationOutboxService outboxService,
      StudentNumberReservations numberReservations,
      Clock clock,
      StudentEntryOptionPreferenceRepository entryOptionPreferenceRepository) {
    this.studentRepository = studentRepository;
    this.enrolmentRepository = enrolmentRepository;
    this.conversionRepository = conversionRepository;
    this.statusEventRepository = statusEventRepository;
    this.outboxService = outboxService;
    this.numberReservations = numberReservations;
    this.clock = clock;
    this.entryOptionPreferenceRepository = entryOptionPreferenceRepository;
  }

  public StudentConversionService(
      StudentProfileRepository studentRepository,
      StudentProgrammeEnrolmentRepository enrolmentRepository,
      StudentConversionRequestRepository conversionRepository,
      StudentStatusEventRepository statusEventRepository,
      StudentRecordsIntegrationOutboxService outboxService,
      StudentNumberReservations numberReservations,
      Clock clock) {
    this(
        studentRepository,
        enrolmentRepository,
        conversionRepository,
        statusEventRepository,
        outboxService,
        numberReservations,
        clock,
        null);
  }

  @Transactional
  public StudentConversionSummary startConversion(AcceptedOfferReadyForConversionEvent event) {
    StudentConversionRequest existing =
        conversionRepository.findBySourceOfferIdAndDeletedAtIsNull(event.offerId()).orElse(null);
    if (existing != null) return StudentConversionSummary.from(existing);
    validate(event);
    if (event.previousStudyDeclared()
        || studentRepository.findByUserIdAndDeletedAtIsNull(event.applicantUserId()).isPresent())
      throw new IllegalStateException("Registry must verify the returning student first.");
    var student =
        studentRepository.saveAndFlush(
            new StudentProfile(
                numberReservations
                    .reserve(
                        new OfferRegistration.Request(
                            event.applicantUserId(),
                            event.offerId(),
                            event.applicantCategoryCode(),
                            event.commencementDate().getYear(),
                            false))
                    .registrationNumber(),
                event));
    return createEnrolment(event, student, true);
  }

  boolean converted(UUID offerId) {
    return conversionRepository.findBySourceOfferIdAndDeletedAtIsNull(offerId).isPresent();
  }

  @Transactional
  public StudentConversionSummary startForVerifiedStudent(
      AcceptedOfferReadyForConversionEvent event, StudentProfile student) {
    var existing = conversionRepository.findBySourceOfferIdAndDeletedAtIsNull(event.offerId());
    if (existing.isPresent()) return StudentConversionSummary.from(existing.get());
    if (!student.getUserId().equals(event.applicantUserId()))
      throw new IllegalStateException("Historical identity belongs to another user.");
    if (!java.util.Set.of(StudentStatus.ACTIVE, StudentStatus.GRADUATED, StudentStatus.INACTIVE)
        .contains(student.getStatus()))
      throw new IllegalStateException(
          "Resolve the historical student status through Registry before readmission.");
    if (enrolmentRepository
        .findAllByStudentIdAndDeletedAtIsNullOrderByCommencementDateDesc(student.getId())
        .stream()
        .anyMatch(
            row ->
                java.util.Set.of(
                        ProgrammeEnrolmentStatus.PROVISIONING,
                        ProgrammeEnrolmentStatus.ACTIVE,
                        ProgrammeEnrolmentStatus.DEFERRED,
                        ProgrammeEnrolmentStatus.SUSPENDED)
                    .contains(row.getStatus())))
      throw new IllegalStateException(
          "Resolve the current programme enrolment before readmission.");
    return createEnrolment(event, student, false);
  }

  private StudentConversionSummary createEnrolment(
      AcceptedOfferReadyForConversionEvent event, StudentProfile student, boolean firstAdmission) {
    Instant now = clock.instant();
    StudentProgrammeEnrolment enrolment =
        enrolmentRepository.saveAndFlush(new StudentProgrammeEnrolment(student, event));
    if (entryOptionPreferenceRepository != null
        && event.entryOptionPreferences() != null
        && !event.entryOptionPreferences().isEmpty()) {
      entryOptionPreferenceRepository.saveAll(
          event.entryOptionPreferences().stream()
              .map(preference -> new StudentEntryOptionPreference(enrolment, preference))
              .toList());
    }
    StudentConversionRequest conversion =
        conversionRepository.saveAndFlush(
            new StudentConversionRequest(
                event.eventId(), event.applicationId(), event.offerId(), student, enrolment, now));
    if (firstAdmission)
      statusEventRepository.save(
          new StudentStatusEvent(
              student,
              null,
              StudentStatus.PROVISIONING,
              "Accepted offer received; finance and portal provisioning requested.",
              now));
    outboxService.enqueueProvisioningRequests(conversion);
    return StudentConversionSummary.from(conversion);
  }

  @Transactional
  public void recordFinanceProvisioning(
      UUID conversionRequestId, boolean successful, String failureReason) {
    StudentConversionRequest conversion = conversion(conversionRequestId);
    if (conversion.recordFinanceProvisioning(successful, failureReason))
      completeWhenReady(conversion);
  }

  @Transactional
  public void recordPortalProvisioning(
      UUID conversionRequestId, boolean successful, String failureReason) {
    StudentConversionRequest conversion = conversion(conversionRequestId);
    if (conversion.recordPortalProvisioning(successful, failureReason))
      completeWhenReady(conversion);
  }

  public record EnrolmentPage(
      List<StudentConversionRequestRepository.EnrolmentOption> items, long totalElements) {}

  @Transactional(readOnly = true)
  public EnrolmentPage studentEnrolments(
      String search, List<UUID> ids, boolean activeStudent, int page, int size) {
    if (ids != null && ids.size() > 100)
      throw new IllegalArgumentException("Select at most 100 enrolments.");
    var matches =
        conversionRepository.enrolments(
            RegisterQuery.pattern(search.trim(), false),
            activeStudent,
            ids != null,
            ids == null ? List.of() : ids,
            RegisterQuery.page(page, size));
    return new EnrolmentPage(matches.getContent(), matches.getTotalElements());
  }

  @Transactional(readOnly = true)
  public List<StudentConversionSummary> listConversions() {
    return conversionRepository.findAllByDeletedAtIsNullOrderByRequestedAtDesc().stream()
        .map(StudentConversionSummary::from)
        .toList();
  }

  @Transactional
  public StudentConversionSummary retryProvisioning(
      UUID conversionRequestId, String reason, UUID actorUserId) {
    StudentConversionRequest conversion = conversion(conversionRequestId);
    conversion.retryProvisioning(reason, actorUserId, clock.instant());
    outboxService.enqueueProvisioningRequests(conversion);
    return StudentConversionSummary.from(conversion);
  }

  private void completeWhenReady(StudentConversionRequest conversion) {
    if (!conversion.canComplete()) return;
    Instant now = clock.instant();
    var previousStatus = conversion.getStudent().getStatus();
    conversion.complete(now);
    if (previousStatus != StudentStatus.ACTIVE)
      statusEventRepository.save(
          new StudentStatusEvent(
              conversion.getStudent(),
              previousStatus,
              StudentStatus.ACTIVE,
              "Finance account and student portal access provisioned.",
              now));
    outboxService.enqueueConversionCompleted(conversion);
  }

  private StudentConversionRequest conversion(UUID id) {
    return conversionRepository
        .findById(id)
        .orElseThrow(() -> new IllegalArgumentException("Student conversion request not found."));
  }

  static void validate(AcceptedOfferReadyForConversionEvent event) {
    if (event.eventId() == null
        || event.schemaVersion()
            < AcceptedOfferReadyForConversionEvent.MINIMUM_SUPPORTED_SCHEMA_VERSION
        || event.schemaVersion() > AcceptedOfferReadyForConversionEvent.CURRENT_SCHEMA_VERSION
        || event.applicationId() == null
        || event.offerId() == null
        || event.applicantId() == null
        || event.applicantUserId() == null
        || event.programmeChoiceId() == null
        || event.programmeId() == null
        || (event.programmeVersionId() == null
            && event.schemaVersion()
                < AcceptedOfferReadyForConversionEvent.OPTIONAL_CURRICULUM_SCHEMA_VERSION)
        || event.intakeId() == null
        || event.commencementDate() == null) {
      throw new IllegalArgumentException(
          "Accepted-offer conversion event contract is invalid or unsupported.");
    }
  }
}
