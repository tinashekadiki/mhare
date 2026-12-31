package zw.ac.uz.emhare.studentrecords.registration.eligibility;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationCatalogue;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationModuleOption;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationModuleRequirement;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentFinancialClearanceProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentModuleResultProjection;
import zw.ac.uz.emhare.studentrecords.registration.eligibility.domain.model.StudentProgressionProjection;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationOverrideService;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;

/**
 * Enforces completion eligibility and records the exact facts and overrides used. @author Tinashe K
 */
@Service
public class RegistrationEligibilityService {
  public static final String PREREQUISITE_RULE = "PREREQUISITE";
  public static final String COREQUISITE_RULE = "COREQUISITE";
  public static final String TIMETABLE_RULE = "TIMETABLE_COMPATIBILITY";
  public static final String PROGRESSION_RULE = "ACADEMIC_PROGRESSION";
  public static final String FINANCIAL_CLEARANCE_RULE = "FINANCIAL_CLEARANCE";
  public static final String REGISTRATION_LIMITS_RULE = "REGISTRATION_LIMITS";

  private final RegistrationEligibilityProjectionService projections;
  private final RegistrationOverrideService overrides;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public RegistrationEligibilityService(
      RegistrationEligibilityProjectionService projections,
      RegistrationOverrideService overrides,
      ObjectMapper objectMapper,
      Clock clock) {
    this.projections = projections;
    this.overrides = overrides;
    this.objectMapper = objectMapper;
    this.clock = clock;
  }

  @Transactional
  public EligibilityValidation validate(
      RegistrationSession registration,
      List<RegistrationModule> modules,
      RegistrationCatalogue catalogue,
      RegistrationWindow window,
      UUID actorUserId) {
    Instant checkedAt = clock.instant();
    Map<UUID, RegistrationModuleOption> options =
        catalogue.modules().stream()
            .collect(
                Collectors.toMap(RegistrationModuleOption::curriculumModuleId, option -> option));
    Set<UUID> selectedCurriculumIds =
        modules.stream().map(RegistrationModule::getCurriculumModuleId).collect(Collectors.toSet());
    Map<String, Object> evidence = new LinkedHashMap<>();
    evidence.put("checkedAt", checkedAt);
    evidence.put("academicCatalogueProgrammeVersionId", catalogue.programmeVersionId());
    evidence.put("academicPeriodId", catalogue.academicPeriodId());

    validateRequirements(
        registration, modules, options, selectedCurriculumIds, actorUserId, evidence);
    validateTimetable(registration, modules, options, actorUserId, evidence);
    RegistrationRuleConfiguration configuration = configuration(window);
    validateProgression(registration, configuration, actorUserId, evidence);
    validateFinancialClearance(registration, configuration, actorUserId, evidence);
    validateLimits(registration, modules, window, actorUserId, evidence);
    return new EligibilityValidation(toJson(evidence), checkedAt);
  }

  public boolean requiresFinancialClearance(RegistrationWindow window) {
    return configuration(window).requireFinancialClearance();
  }

  private void validateRequirements(
      RegistrationSession registration,
      List<RegistrationModule> modules,
      Map<UUID, RegistrationModuleOption> options,
      Set<UUID> selectedCurriculumIds,
      UUID actorUserId,
      Map<String, Object> evidence) {
    List<Map<String, Object>> requirementEvidence = new ArrayList<>();
    for (RegistrationModule module : modules) {
      RegistrationModuleOption option = options.get(module.getCurriculumModuleId());
      if (option == null || option.requirements() == null) continue;
      for (RegistrationModuleRequirement requirement : option.requirements()) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("moduleCode", module.getModuleCode());
        item.put("requiredModuleCode", requirement.requiredModuleCode());
        item.put("requirementType", requirement.requirementType());
        if ("COREQUISITE".equals(requirement.requirementType())) {
          boolean present =
              selectedCurriculumIds.contains(requirement.requiredCurriculumModuleId());
          item.put(
              "status",
              present
                  ? "PASSED"
                  : requireOverride(
                      registration,
                      COREQUISITE_RULE,
                      module.getModuleId(),
                      actorUserId,
                      "Module "
                          + module.getModuleCode()
                          + " requires corequisite "
                          + requirement.requiredModuleCode()
                          + "."));
        } else if ("PREREQUISITE".equals(requirement.requirementType())) {
          StudentModuleResultProjection passedResult =
              projections
                  .passedResults(registration.getStudent().getId(), requirement.requiredModuleId())
                  .stream()
                  .filter(result -> meetsMinimumMark(result, requirement.minimumMark()))
                  .findFirst()
                  .orElse(null);
          if (passedResult == null) {
            item.put(
                "status",
                requireOverride(
                    registration,
                    PREREQUISITE_RULE,
                    module.getModuleId(),
                    actorUserId,
                    "Module "
                        + module.getModuleCode()
                        + " requires a passed result for "
                        + requirement.requiredModuleCode()
                        + minimumMarkMessage(requirement.minimumMark())
                        + "."));
          } else {
            item.put("status", "PASSED");
            item.put("sourceResultId", passedResult.getSourceResultId());
            item.put("sourceVersion", passedResult.getSourceVersion());
            item.put("mark", passedResult.getMark());
          }
        } else {
          throw new IllegalStateException(
              "Academic Setup returned an unsupported Module requirement type.");
        }
        requirementEvidence.add(item);
      }
    }
    evidence.put("moduleRequirements", requirementEvidence);
  }

  private boolean meetsMinimumMark(StudentModuleResultProjection result, BigDecimal minimumMark) {
    return result.isPassed()
        && (minimumMark == null
            || (result.getMark() != null && result.getMark().compareTo(minimumMark) >= 0));
  }

  private String minimumMarkMessage(BigDecimal minimumMark) {
    return minimumMark == null
        ? ""
        : " with at least " + minimumMark.stripTrailingZeros().toPlainString() + "%";
  }

  private void validateTimetable(
      RegistrationSession registration,
      List<RegistrationModule> modules,
      Map<UUID, RegistrationModuleOption> options,
      UUID actorUserId,
      Map<String, Object> evidence) {
    List<ScheduledModule> scheduledModules = new ArrayList<>();
    for (RegistrationModule module : modules) {
      RegistrationModuleOption option = options.get(module.getCurriculumModuleId());
      if (option == null) continue;
      for (TimetableSlot slot : timetableSlots(option.timetableSlotsJson())) {
        scheduledModules.add(new ScheduledModule(module, slot));
      }
    }
    List<Map<String, Object>> conflicts = new ArrayList<>();
    for (int firstIndex = 0; firstIndex < scheduledModules.size(); firstIndex++) {
      ScheduledModule first = scheduledModules.get(firstIndex);
      for (int secondIndex = firstIndex + 1; secondIndex < scheduledModules.size(); secondIndex++) {
        ScheduledModule second = scheduledModules.get(secondIndex);
        if (first.module().getId().equals(second.module().getId())
            || !first.slot().overlaps(second.slot())) continue;
        String status =
            requireOverride(
                registration,
                TIMETABLE_RULE,
                second.module().getModuleId(),
                actorUserId,
                "Modules "
                    + first.module().getModuleCode()
                    + " and "
                    + second.module().getModuleCode()
                    + " have an overlapping timetable slot.");
        conflicts.add(
            Map.of(
                "firstModuleCode", first.module().getModuleCode(),
                "secondModuleCode", second.module().getModuleCode(),
                "dayOfWeek", first.slot().dayOfWeek(),
                "status", status));
      }
    }
    evidence.put("timetable", conflicts.isEmpty() ? Map.of("status", "PASSED") : conflicts);
  }

  private void validateProgression(
      RegistrationSession registration,
      RegistrationRuleConfiguration configuration,
      UUID actorUserId,
      Map<String, Object> evidence) {
    if (!configuration.requireProgression() || registration.getProgrammePeriodNumber() == 1) {
      evidence.put("progression", Map.of("status", "NOT_REQUIRED"));
      return;
    }
    StudentProgressionProjection progression =
        projections.latestProgression(
            registration.getStudent().getId(), registration.getProgrammeEnrolment().getId());
    if (progression == null
        || !progression.isProgressionAllowed()
        || progression.getAllowedStage() < registration.getProgrammePeriodNumber()) {
      evidence.put(
          "progression",
          Map.of(
              "status",
              requireOverride(
                  registration,
                  PROGRESSION_RULE,
                  null,
                  actorUserId,
                  "A published progression decision does not permit registration at stage "
                      + registration.getProgrammePeriodNumber()
                      + ".")));
      return;
    }
    evidence.put(
        "progression",
        Map.of(
            "status", "PASSED",
            "decisionCode", progression.getDecisionCode(),
            "sourceDecisionId", progression.getSourceDecisionId(),
            "sourceVersion", progression.getSourceVersion(),
            "allowedStage", progression.getAllowedStage()));
  }

  private void validateFinancialClearance(
      RegistrationSession registration,
      RegistrationRuleConfiguration configuration,
      UUID actorUserId,
      Map<String, Object> evidence) {
    if (!configuration.requireFinancialClearance()) {
      evidence.put("financialClearance", Map.of("status", "NOT_REQUIRED"));
      return;
    }
    var studentId = registration.getStudent().getId();
    var enrolmentId = registration.getProgrammeEnrolment().getId();
    var periodId = registration.getAcademicPeriodId();
    StudentFinancialClearanceProjection clearance;
    if (registration.getFinancialClearanceRequestedAt() != null) {
      UUID requestId =
          RegistrationSession.clearanceRequestId(
              registration.getId(), registration.getFinancialClearanceRequestSequence());
      clearance = projections.clearanceForRequest(studentId, enrolmentId, periodId, requestId);
      if (clearance == null)
        throw new IllegalStateException("Waiting for the latest Finance clearance decision.");
    } else {
      clearance = projections.latestClearance(studentId, enrolmentId, periodId);
    }
    if (clearance == null || !clearance.isCleared()) {
      evidence.put(
          "financialClearance",
          Map.of(
              "status",
              requireOverride(
                  registration,
                  FINANCIAL_CLEARANCE_RULE,
                  null,
                  actorUserId,
                  "Finance has not published registration clearance for this academic period.")));
      return;
    }
    evidence.put(
        "financialClearance",
        Map.of(
            "status", "PASSED",
            "clearanceCode", clearance.getClearanceCode(),
            "sourceClearanceId", clearance.getSourceClearanceId(),
            "sourceVersion", clearance.getSourceVersion(),
            "checkedAt", clearance.getCheckedAt()));
  }

  private void validateLimits(
      RegistrationSession registration,
      List<RegistrationModule> modules,
      RegistrationWindow window,
      UUID actorUserId,
      Map<String, Object> evidence) {
    if (window == null) {
      evidence.put("registrationLimits", Map.of("status", "NOT_CONFIGURED"));
      return;
    }
    BigDecimal credits =
        modules.stream()
            .map(RegistrationModule::getCreditValue)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    try {
      window.validateLimits(modules.size(), credits);
      evidence.put(
          "registrationLimits",
          Map.of("status", "PASSED", "moduleCount", modules.size(), "credits", credits));
    } catch (IllegalStateException exception) {
      evidence.put(
          "registrationLimits",
          Map.of(
              "status",
              requireOverride(
                  registration,
                  REGISTRATION_LIMITS_RULE,
                  null,
                  actorUserId,
                  exception.getMessage()),
              "moduleCount",
              modules.size(),
              "credits",
              credits));
    }
  }

  private String requireOverride(
      RegistrationSession registration,
      String ruleCode,
      UUID moduleId,
      UUID actorUserId,
      String failureMessage) {
    RegistrationOverride override =
        overrides
            .findUsable(
                registration.getStudent().getId(),
                registration.getProgrammeEnrolment().getId(),
                registration.getAcademicPeriodId(),
                ruleCode,
                moduleId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        failureMessage
                            + " Registry must independently approve a scoped, time-bound "
                            + ruleCode
                            + " override."));
    overrides.consume(override.getId(), ruleCode, moduleId, actorUserId);
    return "OVERRIDDEN:" + override.getId();
  }

  private RegistrationRuleConfiguration configuration(RegistrationWindow window) {
    if (window == null || window.getRuleConfigurationJson() == null) {
      return new RegistrationRuleConfiguration(false, false);
    }
    try {
      JsonNode configuration = objectMapper.readTree(window.getRuleConfigurationJson());
      return new RegistrationRuleConfiguration(
          configuration.path("requireProgression").asBoolean(false),
          configuration.path("requireFinancialClearance").asBoolean(false));
    } catch (JacksonException exception) {
      throw new IllegalStateException(
          "The active registration window rule configuration is invalid.", exception);
    }
  }

  private List<TimetableSlot> timetableSlots(String json) {
    if (json == null || json.isBlank()) return List.of();
    try {
      TimetableSlot[] slots = objectMapper.readValue(json, TimetableSlot[].class);
      return slots == null ? List.of() : List.of(slots);
    } catch (JacksonException | IllegalArgumentException exception) {
      throw new IllegalStateException(
          "Academic Setup returned invalid Module timetable slots.", exception);
    }
  }

  private String toJson(Map<String, Object> evidence) {
    try {
      return objectMapper.writeValueAsString(evidence);
    } catch (JacksonException exception) {
      throw new IllegalStateException(
          "Registration eligibility evidence could not be recorded.", exception);
    }
  }

  public record EligibilityValidation(String evidenceJson, Instant checkedAt) {}

  public record RegistrationRuleConfiguration(
      boolean requireProgression, boolean requireFinancialClearance) {}

  public record TimetableSlot(String dayOfWeek, String startsAt, String endsAt) {
    public TimetableSlot {
      DayOfWeek.valueOf(required(dayOfWeek, "Timetable day").toUpperCase());
      LocalTime start = LocalTime.parse(required(startsAt, "Timetable start"));
      LocalTime end = LocalTime.parse(required(endsAt, "Timetable end"));
      if (!end.isAfter(start)) {
        throw new IllegalArgumentException("Timetable slot end must follow its start.");
      }
    }

    boolean overlaps(TimetableSlot other) {
      return DayOfWeek.valueOf(dayOfWeek.toUpperCase())
              == DayOfWeek.valueOf(other.dayOfWeek().toUpperCase())
          && LocalTime.parse(startsAt).isBefore(LocalTime.parse(other.endsAt()))
          && LocalTime.parse(other.startsAt()).isBefore(LocalTime.parse(endsAt));
    }

    private static String required(String value, String label) {
      if (value == null || value.isBlank()) {
        throw new IllegalArgumentException(label + " is required.");
      }
      return value.trim();
    }
  }

  private record ScheduledModule(RegistrationModule module, TimetableSlot slot) {}
}
