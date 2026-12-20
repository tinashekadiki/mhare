package zw.ac.uz.emhare.studentrecords.transfer;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProgrammeEnrolmentRepository;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.ProgrammeTransferRoute;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision.Stage;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision.Status;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferRequest;
import zw.ac.uz.emhare.studentrecords.transfer.infrastructure.persistence.ProgrammeTransferDecisionRepository;
import zw.ac.uz.emhare.studentrecords.transfer.infrastructure.persistence.ProgrammeTransferRequestRepository;

/** Executes the evidence-preserving, sequential programme-change workflow. @author Tinashe K */
@Service
public class ProgrammeTransferService {
  public static final String DEPARTMENT_DECIDE = "STUDENT_RECORDS_TRANSFER_DEPARTMENT_DECIDE";
  public static final String FACULTY_DECIDE = "STUDENT_RECORDS_TRANSFER_FACULTY_DECIDE";
  public static final String CREDIT_EVALUATE = "STUDENT_RECORDS_TRANSFER_CREDIT_EVALUATE";
  public static final String EXECUTE = "STUDENT_RECORDS_TRANSFER_EXECUTE";

  private final ProgrammeTransferRequestRepository requestRepository;
  private final ProgrammeTransferDecisionRepository decisionRepository;
  private final StudentProfileRepository studentRepository;
  private final StudentProgrammeEnrolmentRepository enrolmentRepository;
  private final AcademicRegistrationCatalogueClient academicCatalogueClient;
  private final StudentRecordsIntegrationOutboxService outboxService;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public ProgrammeTransferService(
      ProgrammeTransferRequestRepository requestRepository,
      ProgrammeTransferDecisionRepository decisionRepository,
      StudentProfileRepository studentRepository,
      StudentProgrammeEnrolmentRepository enrolmentRepository,
      AcademicRegistrationCatalogueClient academicCatalogueClient,
      StudentRecordsIntegrationOutboxService outboxService,
      ObjectMapper objectMapper,
      Clock clock) {
    this.requestRepository = requestRepository;
    this.decisionRepository = decisionRepository;
    this.studentRepository = studentRepository;
    this.enrolmentRepository = enrolmentRepository;
    this.academicCatalogueClient = academicCatalogueClient;
    this.outboxService = outboxService;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  private RegisterReader registerReader;

  @org.springframework.beans.factory.annotation.Autowired
  void setRegisterReader(RegisterReader registerReader) {
    this.registerReader = registerReader;
  }

  @Transactional(readOnly = true)
  public Page<ProgrammeTransferSummary> list(int page, int size, Map<String, String> params) {
    return registerReader
        .read(
            ProgrammeTransferRequest.class,
            "from ProgrammeTransferRequest r where r.deletedAt is null",
            Map.of(),
            Map.of(
                "status",
                List.of("r.status"),
                "requestedAt",
                List.of("r.requestedAt"),
                "studentNumber",
                List.of("r.student.studentNumber"),
                "programme",
                List.of(
                    "r.targetProgrammeCode",
                    "r.targetProgrammeName",
                    "r.sourceEnrolment.programmeCode"),
                "reason",
                List.of("r.reason")),
            "r.requestedAt desc",
            params,
            RegisterQuery.page(page, size))
        .map(this::summary);
  }

  @Transactional
  public ProgrammeTransferSummary request(Request command, UUID actor) {
    StudentProfile student =
        studentRepository
            .findByIdAndDeletedAtIsNull(command.studentId())
            .orElseThrow(() -> new IllegalArgumentException("Student was not found."));
    StudentProgrammeEnrolment source =
        enrolmentRepository
            .findByIdAndDeletedAtIsNull(command.sourceEnrolmentId())
            .orElseThrow(
                () -> new IllegalArgumentException("Source programme enrolment was not found."));
    if (!source.getStudent().getId().equals(student.getId())) {
      throw new IllegalArgumentException(
          "Source programme enrolment does not belong to the student.");
    }
    if (requestRepository.existsBySourceEnrolmentIdAndStatusInAndDeletedAtIsNull(
        source.getId(),
        List.of(
            ProgrammeTransferRequest.Status.REQUESTED,
            ProgrammeTransferRequest.Status.IN_REVIEW))) {
      throw new IllegalStateException("The source enrolment already has a pending transfer.");
    }

    ProgrammeTransferRoute route =
        academicCatalogueClient.getProgrammeTransferRoute(
            source.getProgrammeId(),
            command.targetProgrammeId(),
            command.targetProgrammeVersionId());
    ProgrammeTransferRequest request =
        requestRepository.saveAndFlush(
            new ProgrammeTransferRequest(
                student,
                source,
                route.targetProgrammeId(),
                route.targetProgrammeVersionId(),
                route.targetProgrammeCode(),
                route.targetProgrammeName(),
                route.sourceAcademicUnit().id(),
                route.sourceAcademicUnit().name(),
                route.targetAcademicUnit().id(),
                route.targetAcademicUnit().name(),
                route.sourceFaculty().id(),
                route.sourceFaculty().name(),
                route.targetFaculty().id(),
                route.targetFaculty().name(),
                route.sameFaculty(),
                command.transferKind(),
                command.requestedSpecialisation(),
                command.effectiveDate(),
                json(command.equivalenceEvidence()),
                command.reason(),
                actor,
                clock.instant()));
    decisionRepository.saveAllAndFlush(decisionRoute(request));
    return summary(request);
  }

  @Transactional
  public ProgrammeTransferSummary decide(
      UUID requestId, Stage stage, Decision command, UUID actor) {
    ProgrammeTransferRequest request =
        requestRepository
            .findById(requestId)
            .orElseThrow(
                () -> new IllegalArgumentException("Programme transfer request was not found."));
    if (request.getCurrentDecisionStage() != stage) {
      throw new IllegalStateException(
          "The current programme-transfer stage is " + request.getCurrentDecisionStage() + ".");
    }
    ProgrammeTransferDecision decision =
        decisionRepository
            .findByTransferRequestIdAndDecisionStageAndDeletedAtIsNull(requestId, stage)
            .orElseThrow(
                () ->
                    new IllegalStateException("Programme-transfer decision route is incomplete."));
    decision.decide(
        command.approve(), actor, command.reason(), json(command.evidence()), clock.instant());
    decisionRepository.saveAndFlush(decision);
    if (!command.approve()) {
      request.reject(actor, command.reason(), clock.instant());
      return summary(request);
    }

    ProgrammeTransferDecision next =
        decisionRepository
            .findFirstByTransferRequestIdAndStatusAndDeletedAtIsNullOrderByStageOrderAsc(
                requestId, Status.PENDING)
            .orElse(null);
    if (next != null) {
      request.advanceTo(next.getDecisionStage());
      return summary(request);
    }
    applyTransfer(request, actor, command.reason());
    return summary(request);
  }

  private List<ProgrammeTransferDecision> decisionRoute(ProgrammeTransferRequest request) {
    boolean sameAcademicUnit =
        request.getSourceAcademicUnitId().equals(request.getTargetAcademicUnitId());
    return List.of(
        decision(request, Stage.CURRENT_DEPARTMENT_REVIEW, 1, DEPARTMENT_DECIDE, false),
        decision(request, Stage.TARGET_DEPARTMENT_REVIEW, 2, DEPARTMENT_DECIDE, sameAcademicUnit),
        decision(request, Stage.CURRENT_FACULTY_APPROVAL, 3, FACULTY_DECIDE, false),
        decision(
            request, Stage.TARGET_FACULTY_APPROVAL, 4, FACULTY_DECIDE, request.isSameFaculty()),
        decision(request, Stage.REGISTRY_CREDIT_EVALUATION, 5, CREDIT_EVALUATE, false),
        decision(request, Stage.REGISTRY_FINAL_APPROVAL, 6, EXECUTE, false));
  }

  private ProgrammeTransferDecision decision(
      ProgrammeTransferRequest request,
      Stage stage,
      int order,
      String capability,
      boolean skipped) {
    return new ProgrammeTransferDecision(request, stage, order, capability, skipped);
  }

  private void applyTransfer(ProgrammeTransferRequest request, UUID actor, String reason) {
    StudentProgrammeEnrolment source = request.getSourceEnrolment();
    if (!source.isActive()) {
      throw new IllegalStateException(
          "The source enrolment is no longer active, so the transfer cannot be executed.");
    }
    var now = clock.instant();
    StudentProgrammeEnrolment target =
        new StudentProgrammeEnrolment(
            source,
            request.getTargetProgrammeId(),
            request.getTargetProgrammeVersionId(),
            request.getTargetProgrammeCode(),
            request.getTargetProgrammeName(),
            request.getEffectiveDate(),
            actor,
            now);
    source.markTransferred("Transferred under request " + request.getId() + ": " + reason, now);
    enrolmentRepository.saveAndFlush(source);
    enrolmentRepository.saveAndFlush(target);
    request.approveAndApply(actor, reason, now, target);
    outboxService.enqueueProgrammeTransferApplied(request, target);
  }

  private String json(Map<String, Object> evidence) {
    try {
      return objectMapper.writeValueAsString(evidence == null ? Map.of() : evidence);
    } catch (JacksonException exception) {
      throw new IllegalArgumentException("Transfer evidence is not valid JSON.", exception);
    }
  }

  private ProgrammeTransferSummary summary(ProgrammeTransferRequest request) {
    var source = request.getSourceEnrolment();
    List<ProgrammeTransferDecisionSummary> decisions =
        request.getId() == null
            ? List.of()
            : decisionRepository
                .findAllByTransferRequestIdAndDeletedAtIsNullOrderByStageOrderAsc(request.getId())
                .stream()
                .map(this::decisionSummary)
                .toList();
    return new ProgrammeTransferSummary(
        request.getId(),
        request.getStudent().getId(),
        request.getStudent().getStudentNumber(),
        source.getId(),
        source.getProgrammeCode(),
        source.getProgrammeName(),
        request.getTargetProgrammeId(),
        request.getTargetProgrammeVersionId(),
        request.getTargetProgrammeCode(),
        request.getTargetProgrammeName(),
        request.getSourceAcademicUnitId(),
        request.getSourceAcademicUnitName(),
        request.getTargetAcademicUnitId(),
        request.getTargetAcademicUnitName(),
        request.getSourceFacultyId(),
        request.getSourceFacultyName(),
        request.getTargetFacultyId(),
        request.getTargetFacultyName(),
        request.isSameFaculty(),
        request.getTransferKind(),
        request.getRequestedSpecialisation(),
        request.getEffectiveDate(),
        request.getEquivalenceEvidenceJson(),
        request.getStatus(),
        request.getCurrentDecisionStage(),
        request.getReason(),
        request.getRequestedByUserId(),
        request.getRequestedAt(),
        request.getDecidedByUserId(),
        request.getDecidedAt(),
        request.getDecisionReason(),
        request.getCreatedEnrolment() == null ? null : request.getCreatedEnrolment().getId(),
        request.getAppliedAt(),
        decisions,
        request.getVersion());
  }

  private ProgrammeTransferDecisionSummary decisionSummary(ProgrammeTransferDecision decision) {
    return new ProgrammeTransferDecisionSummary(
        decision.getId(),
        decision.getDecisionStage(),
        decision.getStageOrder(),
        decision.getStatus(),
        decision.getRequiredCapability(),
        decision.getDecisionByUserId(),
        decision.getDecisionAt(),
        decision.getDecisionReason(),
        decision.getEvidenceJson(),
        decision.getVersion());
  }

  public record Request(
      UUID studentId,
      UUID sourceEnrolmentId,
      UUID targetProgrammeId,
      UUID targetProgrammeVersionId,
      ProgrammeTransferRequest.Kind transferKind,
      String requestedSpecialisation,
      LocalDate effectiveDate,
      Map<String, Object> equivalenceEvidence,
      String reason) {}

  public record Decision(boolean approve, String reason, Map<String, Object> evidence) {}
}
