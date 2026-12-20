package zw.ac.uz.emhare.studentrecords.registration.amendment;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.studentrecords.integration.StudentRecordsIntegrationOutboxService;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationCatalogue;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationModuleOption;
import zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model.RegistrationAmendment;
import zw.ac.uz.emhare.studentrecords.registration.amendment.infrastructure.persistence.RegistrationAmendmentRepository;
import zw.ac.uz.emhare.studentrecords.registration.capacity.ModuleCapacityService;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.ModuleSelectionSource;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationStatus;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityService;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.RegistrationEligibilityService.EligibilityValidation;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationWindowPolicyService;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowContext;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationModuleRepository;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationSessionRepository;

/** Governs immutable confirmed-registration amendments. @author Tinashe K */
@Service
public class RegistrationAmendmentService {
  private final RegistrationAmendmentRepository amendmentRepository;
  private final RegistrationSessionRepository sessionRepository;
  private final RegistrationModuleRepository moduleRepository;
  private final AcademicRegistrationCatalogueClient catalogueClient;
  private final RegistrationWindowPolicyService windowPolicyService;
  private final StudentRecordsIntegrationOutboxService outboxService;
  private final ObjectMapper objectMapper;
  private final Clock clock;
  private RegistrationEligibilityService eligibilityService;
  private ModuleCapacityService capacityService;

  public RegistrationAmendmentService(
      RegistrationAmendmentRepository amendmentRepository,
      RegistrationSessionRepository sessionRepository,
      RegistrationModuleRepository moduleRepository,
      AcademicRegistrationCatalogueClient catalogueClient,
      RegistrationWindowPolicyService windowPolicyService,
      StudentRecordsIntegrationOutboxService outboxService,
      ObjectMapper objectMapper,
      Clock clock) {
    this.amendmentRepository = amendmentRepository;
    this.sessionRepository = sessionRepository;
    this.moduleRepository = moduleRepository;
    this.catalogueClient = catalogueClient;
    this.windowPolicyService = windowPolicyService;
    this.outboxService = outboxService;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  @Autowired
  void setRegistrationEligibilityService(RegistrationEligibilityService eligibilityService) {
    this.eligibilityService = eligibilityService;
  }

  @Autowired
  void setModuleCapacityService(ModuleCapacityService capacityService) {
    this.capacityService = capacityService;
  }

  private RegisterReader registerReader;

  @org.springframework.beans.factory.annotation.Autowired
  void setRegisterReader(RegisterReader registerReader) {
    this.registerReader = registerReader;
  }

  @Transactional(readOnly = true)
  public Page<RegistrationAmendmentSummary> list(int page, int size, Map<String, String> params) {
    return registerReader
        .read(
            RegistrationAmendment.class,
            "from RegistrationAmendment r where r.deletedAt is null",
            Map.of(),
            Map.of(
                "status",
                List.of("r.status"),
                "requestedAt",
                List.of("r.requestedAt"),
                "registrationNumber",
                List.of("r.registrationSession.registrationNumber"),
                "amendmentNumber",
                List.of("r.amendmentNumber"),
                "reason",
                List.of("r.reason")),
            "r.requestedAt desc",
            params,
            RegisterQuery.page(page, size))
        .map(this::summary);
  }

  @Transactional
  public RegistrationAmendmentSummary request(
      UUID registrationId, Set<UUID> proposedCurriculumModuleIds, String reason, UUID actorUserId) {
    RegistrationSession registration = requireRegistration(registrationId);
    if (registration.getStatus() != RegistrationStatus.CONFIRMED) {
      throw new IllegalStateException("Only a confirmed registration can be amended.");
    }
    if (amendmentRepository.existsByRegistrationSessionIdAndStatusAndDeletedAtIsNull(
        registrationId, RegistrationAmendment.Status.REQUESTED)) {
      throw new IllegalStateException("This registration already has a pending amendment.");
    }
    RegistrationCatalogue catalogue =
        catalogueClient.getRegistrationCatalogue(
            registration.getAcademicPeriodId(),
            registration.getProgrammeVersionId(),
            registration.getProgrammePeriodNumber());
    Map<UUID, RegistrationModuleOption> options = new LinkedHashMap<>();
    catalogue.modules().forEach(option -> options.put(option.curriculumModuleId(), option));
    validateProposedModules(proposedCurriculumModuleIds, options, catalogue);

    List<RegistrationModule> before =
        moduleRepository.findAllByRegistrationSessionIdOrderBySortOrderAsc(registrationId);
    Set<UUID> beforeIds = new HashSet<>();
    Map<UUID, ModuleSelectionSource> existingSources = new HashMap<>();
    for (RegistrationModule module : before) {
      beforeIds.add(module.getCurriculumModuleId());
      existingSources.put(module.getCurriculumModuleId(), module.getSelectionSource());
      if ((module.getSelectionSource() == ModuleSelectionSource.CARRY
              || module.getSelectionSource() == ModuleSelectionSource.REPEAT)
          && !proposedCurriculumModuleIds.contains(module.getCurriculumModuleId())) {
        throw new IllegalStateException(
            "Required carry and repeat Modules cannot be dropped by an amendment.");
      }
    }
    if (beforeIds.equals(proposedCurriculumModuleIds)) {
      throw new IllegalArgumentException("The amendment must change at least one Module.");
    }

    RegistrationWindowContext context =
        new RegistrationWindowContext(
            registration.getAcademicPeriodId(),
            registration.getProgrammeLevelId(),
            registration.getOwningAcademicUnitId(),
            registration.getProgrammeEnrolment().getProgrammeId(),
            registration.getStudent().getStudentType(),
            registration.getProgrammePeriodNumber());
    RegistrationWindow window =
        windowPolicyService
            .resolveForWindowType(context, RegistrationWindowType.ADD_DROP)
            .orElse(null);
    List<RegistrationModuleOption> proposedOptions =
        orderedOptions(proposedCurriculumModuleIds, options);
    List<RegistrationModule> proposedModules =
        proposedOptions.stream()
            .map(
                option ->
                    new RegistrationModule(
                        registration,
                        option,
                        existingSources.getOrDefault(
                            option.curriculumModuleId(),
                            "COMPULSORY".equals(option.moduleType())
                                ? ModuleSelectionSource.AUTO_COMPULSORY
                                : ModuleSelectionSource.STAFF_ELECTIVE)))
            .toList();
    EligibilityValidation validation =
        eligibilityService == null
            ? null
            : eligibilityService.validate(
                registration, proposedModules, catalogue, window, actorUserId);

    boolean approvalRequired = window == null;
    RegistrationAmendment amendment =
        new RegistrationAmendment(
            registration,
            (int) amendmentRepository.countByRegistrationSessionIdAndDeletedAtIsNull(registrationId)
                + 1,
            reason,
            json(before.stream().map(this::moduleSnapshot).toList()),
            json(proposedModules.stream().map(this::proposedModuleSnapshot).toList()),
            window,
            null,
            approvalRequired,
            actorUserId,
            clock.instant());
    if (validation != null) {
      amendment.recordEligibilityEvidence(validation.evidenceJson(), validation.checkedAt());
    }
    amendmentRepository.saveAndFlush(amendment);

    List<RegistrationModuleOption> addedOptions =
        proposedOptions.stream()
            .filter(option -> !beforeIds.contains(option.curriculumModuleId()))
            .toList();
    projectAndReserveAddedCapacity(registration, amendment, addedOptions, actorUserId);
    if (!approvalRequired) {
      amendment.applyAutomatically(actorUserId, clock.instant());
      applyAmendmentChange(
          registration, amendment, beforeIds, proposedCurriculumModuleIds, actorUserId);
      outboxService.enqueueRegistrationAmendmentApplied(amendment);
    }
    return summary(amendment);
  }

  @Transactional
  public RegistrationAmendmentSummary decide(
      UUID id, boolean approve, String reason, UUID actorUserId) {
    RegistrationAmendment amendment =
        amendmentRepository
            .findById(id)
            .orElseThrow(
                () -> new IllegalArgumentException("Registration amendment was not found."));
    amendment.decide(approve, actorUserId, reason, clock.instant());
    if (approve) {
      applyAmendmentChange(
          amendment.getRegistrationSession(),
          amendment,
          curriculumIds(amendment.getBeforeModulesJson()),
          curriculumIds(amendment.getProposedModulesJson()),
          actorUserId);
      outboxService.enqueueRegistrationAmendmentApplied(amendment);
    } else if (capacityService != null) {
      capacityService.releaseAmendment(amendment, "Registration amendment was rejected.");
    }
    return summary(amendment);
  }

  private void validateProposedModules(
      Set<UUID> proposedIds,
      Map<UUID, RegistrationModuleOption> options,
      RegistrationCatalogue catalogue) {
    if (proposedIds == null
        || proposedIds.isEmpty()
        || !options.keySet().containsAll(proposedIds)) {
      throw new IllegalArgumentException(
          "Every proposed Module must belong to the current approved curriculum.");
    }
    if (catalogue.modules().stream()
        .anyMatch(
            option ->
                "COMPULSORY".equals(option.moduleType())
                    && !proposedIds.contains(option.curriculumModuleId()))) {
      throw new IllegalStateException("Compulsory Modules cannot be dropped by an amendment.");
    }
  }

  private List<RegistrationModuleOption> orderedOptions(
      Set<UUID> proposedIds, Map<UUID, RegistrationModuleOption> options) {
    return proposedIds.stream()
        .map(options::get)
        .sorted(Comparator.comparingInt(RegistrationModuleOption::sortOrder))
        .toList();
  }

  private void projectAndReserveAddedCapacity(
      RegistrationSession registration,
      RegistrationAmendment amendment,
      List<RegistrationModuleOption> addedOptions,
      UUID actorUserId) {
    if (capacityService == null) return;
    for (RegistrationModuleOption option : addedOptions) {
      if (option.capacityLimit() != null) {
        capacityService.project(
            registration.getAcademicPeriodId(),
            option.curriculumModuleId(),
            option.moduleId(),
            option.capacityLimit(),
            "ACADEMIC_SETUP",
            option.offeringPolicyVersion() == null ? 0 : option.offeringPolicyVersion());
      }
    }
    capacityService.reserveAmendment(registration, amendment, addedOptions, actorUserId);
  }

  private void applyAmendmentChange(
      RegistrationSession registration,
      RegistrationAmendment amendment,
      Set<UUID> beforeIds,
      Set<UUID> proposedIds,
      UUID actorUserId) {
    if (capacityService != null) capacityService.confirmAmendment(amendment);
    applyModuleSnapshot(registration, amendment, proposedIds, actorUserId);
    Set<UUID> droppedIds = new HashSet<>(beforeIds);
    droppedIds.removeAll(proposedIds);
    if (capacityService != null) {
      capacityService.releaseDroppedModules(
          registration,
          droppedIds,
          "Module was removed by applied registration amendment "
              + amendment.getAmendmentNumber()
              + ".");
    }
  }

  private void applyModuleSnapshot(
      RegistrationSession registration,
      RegistrationAmendment amendment,
      Set<UUID> proposedIds,
      UUID actorUserId) {
    List<RegistrationModule> currentModules =
        moduleRepository.findAllByRegistrationSessionIdOrderBySortOrderAsc(registration.getId());
    Set<UUID> currentIds =
        currentModules.stream()
            .map(RegistrationModule::getCurriculumModuleId)
            .collect(java.util.stream.Collectors.toSet());
    List<RegistrationModule> droppedModules =
        currentModules.stream()
            .filter(module -> !proposedIds.contains(module.getCurriculumModuleId()))
            .toList();
    droppedModules.forEach(module -> module.markDeleted(actorUserId));
    if (!droppedModules.isEmpty()) moduleRepository.saveAll(droppedModules);

    List<RegistrationModule> addedModules =
        proposedModuleSnapshots(amendment.getProposedModulesJson()).stream()
            .filter(snapshot -> !currentIds.contains(snapshot.option().curriculumModuleId()))
            .map(
                snapshot ->
                    new RegistrationModule(
                        registration, snapshot.option(), snapshot.selectionSource()))
            .toList();
    if (!addedModules.isEmpty()) moduleRepository.saveAllAndFlush(addedModules);
  }

  private Set<UUID> curriculumIds(String snapshotJson) {
    try {
      var values = objectMapper.readTree(snapshotJson);
      Set<UUID> ids = new HashSet<>();
      for (var value : values) {
        ids.add(UUID.fromString(value.path("curriculumModuleId").asText()));
      }
      return ids;
    } catch (JacksonException | IllegalArgumentException exception) {
      throw new IllegalStateException("Registration amendment snapshot is invalid.", exception);
    }
  }

  private Map<String, Object> moduleSnapshot(RegistrationModule module) {
    return Map.of(
        "registrationModuleId", module.getId(),
        "curriculumModuleId", module.getCurriculumModuleId(),
        "moduleId", module.getModuleId(),
        "moduleCode", module.getModuleCode(),
        "moduleName", module.getModuleName(),
        "creditValue", module.getCreditValue(),
        "selectionSource", module.getSelectionSource().name());
  }

  private Map<String, Object> proposedModuleSnapshot(RegistrationModule module) {
    Map<String, Object> snapshot = new LinkedHashMap<>();
    snapshot.put("curriculumModuleId", module.getCurriculumModuleId());
    snapshot.put("moduleId", module.getModuleId());
    snapshot.put("moduleCode", module.getModuleCode());
    snapshot.put("moduleName", module.getModuleName());
    snapshot.put("creditValue", module.getCreditValue());
    snapshot.put("minimumMarkRequired", module.getMinimumMarkRequired());
    snapshot.put("moduleType", module.getCurriculumModuleType());
    snapshot.put("selectionSource", module.getSelectionSource().name());
    snapshot.put("sortOrder", module.getSortOrder());
    return snapshot;
  }

  private List<ProposedModuleSnapshot> proposedModuleSnapshots(String snapshotJson) {
    try {
      var values = objectMapper.readTree(snapshotJson);
      List<ProposedModuleSnapshot> snapshots = new ArrayList<>();
      for (var value : values) {
        RegistrationModuleOption option =
            new RegistrationModuleOption(
                UUID.fromString(value.path("curriculumModuleId").asText()),
                UUID.fromString(value.path("moduleId").asText()),
                value.path("moduleCode").asText(),
                value.path("moduleName").asText(),
                value.path("moduleType").asText(),
                value.path("creditValue").decimalValue(),
                value.path("minimumMarkRequired").isNull()
                        || value.path("minimumMarkRequired").isMissingNode()
                    ? null
                    : value.path("minimumMarkRequired").decimalValue(),
                value.path("sortOrder").asInt());
        snapshots.add(
            new ProposedModuleSnapshot(
                option, ModuleSelectionSource.valueOf(value.path("selectionSource").asText())));
      }
      return snapshots;
    } catch (JacksonException | IllegalArgumentException exception) {
      throw new IllegalStateException(
          "Proposed registration Module snapshot is invalid.", exception);
    }
  }

  private String json(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JacksonException exception) {
      throw new IllegalStateException("Amendment snapshot could not be serialized.", exception);
    }
  }

  private RegistrationSession requireRegistration(UUID id) {
    return sessionRepository
        .findByIdAndDeletedAtIsNull(id)
        .orElseThrow(() -> new IllegalArgumentException("Registration was not found."));
  }

  private RegistrationAmendmentSummary summary(RegistrationAmendment amendment) {
    return new RegistrationAmendmentSummary(
        amendment.getId(),
        amendment.getRegistrationSession().getId(),
        amendment.getRegistrationSession().getRegistrationNumber(),
        amendment.getAmendmentNumber(),
        amendment.getStatus(),
        amendment.getReason(),
        amendment.getBeforeModulesJson(),
        amendment.getProposedModulesJson(),
        amendment.getEligibilityEvidenceJson(),
        amendment.getEligibilityCheckedAt(),
        amendment.getRegistrationWindow() == null
            ? null
            : amendment.getRegistrationWindow().getId(),
        amendment.getRegistrationOverride() == null
            ? null
            : amendment.getRegistrationOverride().getId(),
        amendment.isApprovalRequired(),
        amendment.getRequestedByUserId(),
        amendment.getRequestedAt(),
        amendment.getDecidedByUserId(),
        amendment.getDecidedAt(),
        amendment.getDecisionReason(),
        amendment.getAppliedByUserId(),
        amendment.getAppliedAt(),
        amendment.getVersion());
  }

  private record ProposedModuleSnapshot(
      RegistrationModuleOption option, ModuleSelectionSource selectionSource) {}
}
