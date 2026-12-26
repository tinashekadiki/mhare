package zw.ac.uz.emhare.admissions.application;

import jakarta.transaction.Transactional;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.api.model.ConfigureApplicationRouteRequest;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeDocumentRequirement;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeDocumentRequirementCategory;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeProgrammeMapping;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeSection;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeDocumentRequirementCategoryRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeDocumentRequirementRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeProgrammeMappingRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeSectionRepository;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.common.persistence.AuditDescription;
import zw.ac.uz.emhare.common.persistence.EmhareRevisionContext;
import zw.ac.uz.emhare.common.web.ApplicantCategoryLookup;

/** Atomically configures and validates an admissions route before activation. @author Tinashe K */
@Service
public class ApplicationRouteConfigurationService {
  private static final Set<String> SUPPORTED_SECTIONS =
      Set.of(
          "PERSONAL_DETAILS",
          "NEXT_OF_KIN",
          "QUALIFICATIONS",
          "PRIOR_UZ_STUDY",
          "PROFESSIONAL_ACHIEVEMENTS",
          "EMPLOYMENT_HISTORY",
          "REFEREES",
          "PROGRAMME_CHOICES",
          "DOCUMENTS",
          "PAYMENT",
          "REVIEW_DECLARATION");

  private final ApplicationDocumentDefaults documentDefaults;
  private final ApplicantCategoryLookup categories;
  private final ApplicationTypeRepository applicationTypeRepository;
  private final ApplicationTypeProgrammeMappingRepository mappingRepository;
  private final ApplicationTypeSectionRepository sectionRepository;
  private final ApplicationTypeDocumentRequirementRepository documentRepository;
  private final ApplicationTypeDocumentRequirementCategoryRepository documentCategoryRepository;
  private final ApplicationRouteFeeReadiness feeReadiness;
  private final Clock clock;
  private final AcademicSetupCatalogueClient academic;

  public ApplicationRouteConfigurationService(
      ApplicationDocumentDefaults documentDefaults,
      ApplicantCategoryLookup categories,
      ApplicationTypeRepository applicationTypeRepository,
      ApplicationTypeProgrammeMappingRepository mappingRepository,
      ApplicationTypeSectionRepository sectionRepository,
      ApplicationTypeDocumentRequirementRepository documentRepository,
      ApplicationTypeDocumentRequirementCategoryRepository documentCategoryRepository,
      ApplicationRouteFeeReadiness feeReadiness,
      Clock clock,
      AcademicSetupCatalogueClient academic) {
    this.documentDefaults = documentDefaults;
    this.categories = categories;
    this.academic = academic;
    this.feeReadiness = feeReadiness;
    this.applicationTypeRepository = applicationTypeRepository;
    this.mappingRepository = mappingRepository;
    this.sectionRepository = sectionRepository;
    this.documentRepository = documentRepository;
    this.documentCategoryRepository = documentCategoryRepository;
    this.clock = clock;
  }

  @Transactional
  public ApplicationRouteConfigurationSummary configure(
      UUID applicationTypeId,
      UUID actorUserId,
      ConfigureApplicationRouteRequest request,
      String authorization) {
    ApplicationType applicationType =
        applicationTypeRepository
            .findById(applicationTypeId)
            .orElseThrow(() -> new IllegalArgumentException("Application type was not found."));
    applicationType.requireVersion(request.expectedVersion());
    requireDistinct(
        request.programmes().stream()
            .map(ConfigureApplicationRouteRequest.ProgrammeMappingInput::programmeId)
            .toList(),
        "Programme mappings must be distinct.");
    requireDistinct(
        request.sections().stream().map(section -> normalize(section.code())).toList(),
        "Section codes must be distinct.");
    requireDistinct(
        request.documents().stream().map(document -> normalize(document.code())).toList(),
        "Document requirement codes must be distinct.");
    if (request.sections().stream()
        .map(section -> normalize(section.code()))
        .anyMatch(code -> !SUPPORTED_SECTIONS.contains(code))) {
      throw new IllegalArgumentException(
          "Route configuration contains an unsupported application section.");
    }

    String correlationId = EmhareRevisionContext.getCorrelationId().orElse(null);
    boolean used =
        applicationTypeRepository
            .referencedIds(List.of(applicationTypeId))
            .contains(applicationTypeId);
    String description =
        AuditDescription.change(
            request.feeFree() ? request.feeFreeReason() : request.changeReason(),
            request.activate()
                ? "Active application route configured."
                : "Inactive application route configured.",
            used || request.feeFree());
    EmhareRevisionContext.setRequestMetadata(correlationId, description);
    try {
      applicationType.replaceProgrammeScope(request.programmeScope(), actorUserId);
      synchronizeMappings(applicationType, request.programmes());
      synchronizeSections(applicationType, request.sections());
      synchronizeDocuments(applicationType, request.documents(), actorUserId);
      if (request.feeFree()) {
        applicationType.recordFeeFreeDecision(
            actorUserId, request.feeFreeReason(), clock.instant());
      }
      if (request.referenceLetterRequired() != null) {
        applicationType.setReferenceLetterRequired(request.referenceLetterRequired());
      }
      var selection = RouteProgrammeSelection.load(applicationType, mappingRepository);
      var programmes = selection.eligibleIds(academic);
      List<String> blockers = readinessBlockers(applicationType, programmes);
      if (request.activate() && !blockers.isEmpty()) {
        throw new IllegalStateException(
            "Application route is not ready for activation: " + String.join("; ", blockers));
      }
      if (request.activate() && "FEE_STRUCTURE".equals(applicationType.getFeePolicyStatus())) {
        feeReadiness.requirePricedRoute(
            applicationType.getCode(),
            applicationType.getFinanceFeeStructureId(),
            programmes,
            clock.instant(),
            authorization);
      }
      if (request.researchOnly() != null) applicationType.setResearchOnly(request.researchOnly());
      applicationType.setActive(request.activate());
      applicationTypeRepository.saveAndFlush(applicationType);
      return summary(applicationType, blockers, selection, programmes);
    } finally {
      EmhareRevisionContext.setRequestMetadata(correlationId, null);
    }
  }

  @Transactional
  public ApplicationRouteConfigurationSummary configuration(UUID applicationTypeId) {
    ApplicationType applicationType =
        applicationTypeRepository
            .findById(applicationTypeId)
            .orElseThrow(() -> new IllegalArgumentException("Application type was not found."));
    var selection = RouteProgrammeSelection.load(applicationType, mappingRepository);
    var programmes = selection.eligibleIds(academic);
    return summary(
        applicationType, readinessBlockers(applicationType, programmes), selection, programmes);
  }

  private void synchronizeMappings(
      ApplicationType applicationType,
      List<ConfigureApplicationRouteRequest.ProgrammeMappingInput> inputs) {
    Map<UUID, ApplicationTypeProgrammeMapping> existing =
        mappingRepository
            .findAllByApplicationTypeIdAndDeletedAtIsNull(applicationType.getId())
            .stream()
            .collect(
                Collectors.toMap(
                    ApplicationTypeProgrammeMapping::getProgrammeId, Function.identity()));
    Set<UUID> requested =
        inputs.stream()
            .map(ConfigureApplicationRouteRequest.ProgrammeMappingInput::programmeId)
            .collect(Collectors.toSet());
    existing.values().stream()
        .filter(mapping -> !requested.contains(mapping.getProgrammeId()))
        .forEach(ApplicationTypeProgrammeMapping::deactivate);
    inputs.forEach(
        input ->
            existing
                .computeIfAbsent(
                    input.programmeId(),
                    ignored ->
                        new ApplicationTypeProgrammeMapping(
                            applicationType,
                            input.programmeId(),
                            input.programmeCode(),
                            input.programmeName()))
                .refresh(input.programmeCode(), input.programmeName()));
    mappingRepository.saveAllAndFlush(existing.values());
  }

  private void synchronizeSections(
      ApplicationType applicationType, List<ConfigureApplicationRouteRequest.SectionInput> inputs) {
    Map<String, ApplicationTypeSection> existing =
        sectionRepository
            .findAllByApplicationTypeIdAndDeletedAtIsNull(applicationType.getId())
            .stream()
            .collect(
                Collectors.toMap(
                    section -> normalize(section.getSectionCode()), Function.identity()));
    Set<String> requested =
        inputs.stream().map(input -> normalize(input.code())).collect(Collectors.toSet());
    existing.entrySet().stream()
        .filter(entry -> !requested.contains(entry.getKey()))
        .forEach(entry -> entry.getValue().deactivate());
    inputs.forEach(
        input ->
            existing
                .computeIfAbsent(
                    normalize(input.code()),
                    ignored ->
                        new ApplicationTypeSection(
                            applicationType,
                            normalize(input.code()),
                            input.name(),
                            input.required(),
                            input.repeatable(),
                            input.minimumRecords(),
                            input.sortOrder()))
                .configure(
                    input.name(),
                    input.required(),
                    input.repeatable(),
                    input.minimumRecords(),
                    input.sortOrder()));
    sectionRepository.saveAllAndFlush(existing.values());
  }

  private void synchronizeDocuments(
      ApplicationType applicationType,
      List<ConfigureApplicationRouteRequest.DocumentInput> inputs,
      UUID actorUserId) {
    Map<String, ApplicationTypeDocumentRequirement> existing =
        documentRepository
            .findAllByApplicationTypeIdAndDeletedAtIsNull(applicationType.getId())
            .stream()
            .collect(
                Collectors.toMap(
                    document -> normalize(document.getRequirementCode()), Function.identity()));
    Set<String> requested =
        inputs.stream().map(input -> normalize(input.code())).collect(Collectors.toSet());
    existing.entrySet().stream()
        .filter(entry -> !requested.contains(entry.getKey()))
        .forEach(entry -> entry.getValue().deactivate());
    inputs.forEach(
        input ->
            existing
                .computeIfAbsent(
                    normalize(input.code()),
                    ignored ->
                        new ApplicationTypeDocumentRequirement(
                            applicationType,
                            normalize(input.code()),
                            input.name(),
                            input.required(),
                            normalize(input.captureSectionCode()),
                            input.sortOrder()))
                .configure(
                    input.name(),
                    input.required(),
                    normalize(input.captureSectionCode()),
                    input.sortOrder()));
    documentRepository.saveAllAndFlush(existing.values());
    synchronizeDocumentCategories(existing, inputs, actorUserId);
  }

  private void synchronizeDocumentCategories(
      Map<String, ApplicationTypeDocumentRequirement> requirements,
      List<ConfigureApplicationRouteRequest.DocumentInput> inputs,
      UUID actorUserId) {
    var activeCategories = categories.active();
    for (ConfigureApplicationRouteRequest.DocumentInput input : inputs) {
      ApplicationTypeDocumentRequirement requirement = requirements.get(normalize(input.code()));
      List<ApplicationTypeDocumentRequirementCategory> current =
          documentCategoryRepository.findAllByDocumentRequirementIdAndDeletedAtIsNull(
              requirement.getId());
      Set<String> requested =
          input.applicantCategoryCodes().stream()
              .map(zw.ac.uz.emhare.admissions.domain.model.ApplicantCategoryCode::normalize)
              .collect(Collectors.toCollection(LinkedHashSet::new));
      current.stream()
          .filter(category -> !requested.contains(category.getApplicantCategoryCode()))
          .forEach(category -> category.markDeleted(actorUserId));
      Set<String> existingCodes =
          current.stream()
              .filter(category -> !category.isDeleted())
              .map(ApplicationTypeDocumentRequirementCategory::getApplicantCategoryCode)
              .collect(Collectors.toSet());
      requested.stream()
          .filter(code -> !existingCodes.contains(code))
          .forEach(
              code ->
                  current.add(
                      new ApplicationTypeDocumentRequirementCategory(
                          requirement,
                          ApplicantCategoryLookup.requireActive(activeCategories, code))));
      documentCategoryRepository.saveAll(current);
    }
    documentCategoryRepository.flush();
  }

  private List<String> readinessBlockers(
      ApplicationType applicationType, Set<UUID> eligibleProgrammeIds) {
    List<String> blockers = new ArrayList<>();
    if (eligibleProgrammeIds.isEmpty())
      blockers.add("at least one active programme must match the application type");
    List<ApplicationTypeSection> sections =
        sectionRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc(
                applicationType.getId());
    validateRouteEvidence(applicationType.getCode(), sections, blockers);
    if (applicationType.isReferenceLetterRequired()
        && sections.stream()
            .noneMatch(
                section ->
                    "REFEREES".equals(section.getSectionCode())
                        && section.isRequired()
                        && section.getMinimumRecords() > 0)) {
      blockers.add(
          "configure at least one required referee before requiring a confidential letter");
    }
    if (documentRepository
        .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
            applicationType.getId())
        .stream()
        .noneMatch(ApplicationTypeDocumentRequirement::isRequired)) {
      blockers.add("at least one required document definition is required");
    }
    if ("UNCONFIGURED".equals(applicationType.getFeePolicyStatus())) {
      blockers.add("an explicit fee structure or audited fee-free decision is required");
    }
    return List.copyOf(blockers);
  }

  private void validateRouteEvidence(
      String routeCode, List<ApplicationTypeSection> sections, List<String> blockers) {
    Map<String, ApplicationTypeSection> byCode =
        sections.stream()
            .collect(Collectors.toMap(ApplicationTypeSection::getSectionCode, Function.identity()));
    for (String code : mandatorySectionCodes(routeCode)) {
      if (!isRequired(byCode.get(code))) blockers.add(code + " must be a required section");
    }
    Integer threshold = ApplicationSectionTemplate.fixedReferenceCount(routeCode);
    if (threshold != null
        && (byCode.get("REFEREES") == null
            || byCode.get("REFEREES").getMinimumRecords() != threshold)) {
      blockers.add("REFEREES must require exactly " + threshold + " completed responses");
    }
  }

  private static List<String> mandatorySectionCodes(String routeCode) {
    List<String> codes =
        new ArrayList<>(
            List.of(
                "PERSONAL_DETAILS",
                "NEXT_OF_KIN",
                "QUALIFICATIONS",
                "PROGRAMME_CHOICES",
                "PAYMENT",
                "REVIEW_DECLARATION"));
    if (ApplicationSectionTemplate.fixedReferenceCount(routeCode) != null)
      codes.addAll(List.of("EMPLOYMENT_HISTORY", "REFEREES"));
    if ("MBA".equals(routeCode))
      codes.addAll(List.of("PRIOR_UZ_STUDY", "PROFESSIONAL_ACHIEVEMENTS"));
    return List.copyOf(codes);
  }

  private ApplicationRouteConfigurationSummary summary(
      ApplicationType applicationType,
      List<String> blockers,
      RouteProgrammeSelection selection,
      Set<UUID> eligibleProgrammeIds) {
    List<ApplicationTypeSection> sections =
        sectionRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAsc(
                applicationType.getId());
    List<ApplicationTypeDocumentRequirement> documents =
        documentRepository
            .findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderBySortOrderAscRequirementCodeAsc(
                applicationType.getId());
    Map<UUID, List<String>> categoriesByRequirement =
        documentCategoryRepository
            .findAllByDocumentRequirementIdInAndDeletedAtIsNull(
                documents.stream().map(ApplicationTypeDocumentRequirement::getId).toList())
            .stream()
            .collect(
                Collectors.groupingBy(
                    category -> category.getDocumentRequirement().getId(),
                    Collectors.mapping(
                        ApplicationTypeDocumentRequirementCategory::getApplicantCategoryCode,
                        Collectors.toList())));
    return new ApplicationRouteConfigurationSummary(
        applicationType.getId(),
        applicationType.getCode(),
        applicationType.getName(),
        applicationType.isActive(),
        applicationType.isResearchOnly(),
        applicationType.isReferenceLetterRequired(),
        blockers.isEmpty(),
        blockers,
        mandatorySectionCodes(applicationType.getCode()),
        ApplicationSectionTemplate.fixedReferenceCount(applicationType.getCode()),
        eligibleProgrammeIds.size(),
        selection.mappings().stream()
            .map(
                mapping ->
                    new ApplicationRouteConfigurationSummary.ProgrammeMappingSummary(
                        mapping.getProgrammeId(),
                        mapping.getProgrammeCode(),
                        mapping.getProgrammeName()))
            .toList(),
        selection.scope(),
        eligibleProgrammeIds,
        sections.stream()
            .map(
                section ->
                    new ApplicationRouteConfigurationSummary.SectionSummary(
                        section.getId(),
                        section.getSectionCode(),
                        section.getSectionName(),
                        section.isRequired(),
                        section.isRepeatable(),
                        section.getMinimumRecords(),
                        section.getSortOrder()))
            .toList(),
        ApplicationSectionTemplate.defaults(applicationType).stream()
            .filter(
                template ->
                    sections.stream()
                        .noneMatch(section -> section.getSectionCode().equals(template.code())))
            .filter(
                template ->
                    mandatorySectionCodes(applicationType.getCode()).contains(template.code())
                        || sections.isEmpty())
            .map(
                template ->
                    new ApplicationStartOptionsSummary.ApplicationSectionOption(
                        template.code(),
                        template.name(),
                        template.required(),
                        template.repeatable(),
                        template.minimumRecords(),
                        template.sortOrder()))
            .toList(),
        (int) documents.stream().filter(ApplicationTypeDocumentRequirement::isRequired).count(),
        documents.stream()
            .map(
                document ->
                    new ApplicationRouteConfigurationSummary.DocumentRequirementSummary(
                        document.getId(),
                        document.getRequirementCode(),
                        document.getRequirementName(),
                        document.isRequired(),
                        document.getCaptureSectionCode(),
                        categoriesByRequirement.getOrDefault(document.getId(), List.of()),
                        document.getSortOrder()))
            .toList(),
        documents.isEmpty() ? documentDefaults.requirements() : List.of(),
        applicationType.getFeePolicyStatus(),
        applicationType.getVersion());
  }

  private boolean isRequired(ApplicationTypeSection section) {
    return section != null && section.isRequired();
  }

  private String normalize(String value) {
    return value.trim().toUpperCase(Locale.ROOT);
  }

  private void requireDistinct(List<?> values, String message) {
    if (new LinkedHashSet<>(values).size() != values.size())
      throw new IllegalArgumentException(message);
  }
}
