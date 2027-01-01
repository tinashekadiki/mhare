package zw.ac.uz.emhare.admissions.application;

import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.application.ApplicantApplicationWorkspaceViews.*;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeProgrammeMappingRepository;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.http.AcademicSetupHttpService.OpenIntake;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;

/**
 * Apply identity and reference scopes before counting or loading workflow details. @author Tinashe
 * K
 */
@Service
@Transactional(readOnly = true)
public class AdmissionsInteractiveRegister {
  private final RegisterReader reader;
  private final AdmissionsApplicationService applications;
  private final AdmissionsSelectionOfferService selection;
  private final QualificationReferenceDataService reference;
  private final AcademicSetupCatalogueClient academic;
  private final ApplicationTypeProgrammeMappingRepository mapping;
  private final Clock clock;
  private final ApplicantApplicationWorkspaceService workspace;
  private final ApplicantApplicationConfigurationService configuration;

  public AdmissionsInteractiveRegister(
      RegisterReader reader,
      AdmissionsApplicationService applications,
      AdmissionsSelectionOfferService selection,
      QualificationReferenceDataService reference,
      AcademicSetupCatalogueClient academic,
      Clock clock,
      ApplicantApplicationWorkspaceService workspace,
      ApplicantApplicationConfigurationService configuration,
      ApplicationTypeProgrammeMappingRepository mapping) {
    this.mapping = mapping;
    this.workspace = workspace;
    this.configuration = configuration;
    this.reader = reader;
    this.applications = applications;
    this.selection = selection;
    this.reference = reference;
    this.academic = academic;
    this.clock = clock;
  }

  public record Result<T>(List<T> items, long totalElements) {}

  private static Map<String, List<String>> columns(String fields) {
    var columns = new LinkedHashMap<String, List<String>>();
    for (String name : fields.split(" ")) columns.put(name, List.of("r." + name));
    return columns;
  }

  private <T, V> Result<V> page(
      Class<T> type,
      Map<String, String> params,
      String scope,
      Map<String, Object> bindings,
      Map<String, List<String>> fields,
      String order,
      Function<T, V> view) {
    var args = new HashMap<>(bindings);
    var from = new StringBuilder(scope);
    if (params.containsKey("id")) {
      from.append(" and r.id=:requestedId");
      args.put("requestedId", UUID.fromString(params.get("id")));
    }
    for (String key : List.of("ids", "excludeIds")) {
      if (!params.containsKey(key)) continue;
      var ids = params.get(key).split(",", -1);
      if (ids.length > 100) throw new IllegalArgumentException("Select at most 100 IDs.");
      String identifier =
          type == ApplicationProgrammeOptionSnapshot.class
              ? "r.programmeId"
              : type == GradingScaleValue.class ? "r.grade" : "r.id";
      from.append(" and ")
          .append(identifier)
          .append(key.equals("ids") ? " in :ids" : " not in :excludeIds");
      args.put(
          key,
          type == GradingScaleValue.class
              ? List.of(ids)
              : Arrays.stream(ids).map(UUID::fromString).toList());
    }
    var rows =
        reader.read(
            type,
            from.toString(),
            args,
            fields,
            order,
            params,
            RegisterQuery.page(
                Integer.parseInt(params.getOrDefault("page", "0")),
                Integer.parseInt(params.getOrDefault("size", "25"))));
    return new Result<>(rows.stream().map(view).toList(), rows.getTotalElements());
  }

  private Set<UUID> availableTypes(java.util.function.Predicate<Set<UUID>> complete) {
    var scoped = new HashMap<UUID, Set<UUID>>();
    for (var type : mapping.scopedTypes()) {
      if (type.isActive())
        scoped.put(type.getId(), RouteProgrammeSelection.load(type, mapping).eligibleIds(academic));
    }
    var routes = new HashSet<UUID>();
    for (int index = 0; ; index++) {
      var keys = academic.openProgrammeIds(index);
      if (!keys.isEmpty()) {
        mapping.openTypeIds(keys).stream()
            .filter(id -> !scoped.containsKey(id))
            .forEach(routes::add);
        scoped.forEach(
            (id, eligible) -> {
              if (!Collections.disjoint(eligible, keys)) routes.add(id);
            });
      }
      if (keys.size() < 100 || complete.test(routes)) return routes;
    }
  }

  public record Availability(
      List<ApplicationStartOptionsSummary.ApplicantCategoryOption> applicantCategories,
      boolean open) {}

  public Availability availability(String category) {
    return new Availability(
        configuration.categoriesFor(category),
        !availableTypes(matches -> !matches.isEmpty()).isEmpty());
  }

  public Result<ApplicationStartOptionsSummary.ApplicationTypeOption> startTypes(
      Map<String, String> params) {
    // Narrow the requested routes before asking Academic Setup for eligible programme keys.
    var candidates =
        page(
            ApplicationType.class,
            params,
            "from ApplicationType r where r.active=true and (r.programmeRules is not empty or"
                + " exists (select 1 from ApplicationTypeProgrammeMapping m where"
                + " m.applicationType=r and m.active=true))",
            Map.of(),
            columns("code name"),
            "r.name",
            configuration::toApplicationTypeOption);
    if (candidates.totalElements() == 0) return candidates;
    boolean singlePage = candidates.items().size() == candidates.totalElements();
    var types =
        availableTypes(
            matches ->
                singlePage
                    && candidates.items().stream().allMatch(type -> matches.contains(type.id())));
    if (singlePage) {
      var eligible = candidates.items().stream().filter(type -> types.contains(type.id())).toList();
      return new Result<>(eligible, eligible.size());
    }
    if (types.isEmpty()) return new Result<>(List.of(), 0);
    return page(
        ApplicationType.class,
        params,
        "from ApplicationType r where r.active=true and r.id in :types",
        Map.of("types", types),
        columns("code name"),
        "r.name",
        configuration::toApplicationTypeOption);
  }

  public AcademicSetupCatalogueClient.LookupPage<OpenIntake> startIntakes(
      UUID owner, Map<String, String> params) {
    var typeId = UUID.fromString(params.getOrDefault("applicationTypeId", ""));
    var programmes =
        mapping
            .activeScopedType(typeId)
            .map(
                type ->
                    List.copyOf(RouteProgrammeSelection.load(type, mapping).eligibleIds(academic)))
            .orElseGet(() -> mapping.mappedProgrammeIds(typeId));
    if (programmes.isEmpty()) return new AcademicSetupCatalogueClient.LookupPage<>(List.of(), 0);
    var lookup = new HashMap<>(params);
    lookup.remove("excludeIds");
    var occupied = applications.occupiedIntakes(owner);
    if (!occupied.isEmpty()) {
      lookup.put("excludeIds", String.join(",", occupied.stream().map(UUID::toString).toList()));
    }
    return academic.startIntakes(programmes, lookup);
  }

  public record Programme(
      UUID id,
      String code,
      String name,
      String owningAcademicUnitName,
      String programmeVersionCode,
      int minimumEntryOptionSelections,
      int maximumEntryOptionSelections,
      List<ApplicantApplicationWorkspaceService.EntryOptionSnapshot> entryOptions) {}

  public Result<Programme> programmes(UUID owner, Map<String, String> params) {
    return programmes(owner, params, false);
  }

  /**
   * Programmes from the application's snapshot. An Admissions assignment (ADR-0034) lists those not
   * already on the application, in any stage; staff assistance otherwise serves drafts only.
   */
  public Result<Programme> programmes(UUID owner, Map<String, String> params, boolean assignment) {
    var args = new HashMap<String, Object>();
    args.put("application", UUID.fromString(params.getOrDefault("applicationId", "")));
    String scope =
        "from ApplicationProgrammeOptionSnapshot r where r.application.id=:application and"
            + " r.deletedAt is null";
    if (owner != null) {
      scope += " and r.application.applicant.userId=:owner";
      args.put("owner", owner);
    } else if (assignment) {
      scope +=
          " and not exists (select 1 from ApplicationProgrammeChoice c where"
              + " c.application.id=r.application.id and c.programmeId=r.programmeId and"
              + " c.deletedAt is null)";
    } else scope += " and r.application.status=DRAFT";
    return page(
        ApplicationProgrammeOptionSnapshot.class,
        params,
        scope,
        args,
        columns("programmeCode programmeName owningAcademicUnitName"),
        "r.programmeCode",
        r ->
            new Programme(
                r.getProgrammeId(),
                r.getProgrammeCode(),
                r.getProgrammeName(),
                r.getOwningAcademicUnitName(),
                r.getProgrammeVersionCode(),
                r.getMinimumEntryOptionSelections(),
                r.getMaximumEntryOptionSelections(),
                workspace.entryOptions(r.getEntryOptionsJson())));
  }

  public ApplicationStartOptionsSummary.ApplicationTypeOption myRoute(
      UUID owner, UUID applicationId) {
    return page(
            Application.class,
            Map.of("id", applicationId.toString()),
            "from Application r where r.applicant.userId=:owner and r.deletedAt is null",
            Map.of("owner", owner),
            columns("applicationNumber"),
            "r.id",
            r -> configuration.toApplicationTypeOption(r.getApplicationType()))
        .items()
        .stream()
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Application not found."));
  }

  public Result<ApplicationSummary> applications(UUID owner, Map<String, String> params) {
    var fields = columns("applicationNumber intakeCode intakeName status createdAt");
    fields.put("applicationType", List.of("r.applicationType.name", "r.applicationType.code"));
    return page(
        Application.class,
        params,
        "from Application r where r.applicant.userId=:owner and r.deletedAt is null",
        Map.of("owner", owner),
        fields,
        "r.createdAt desc",
        applications::applicantSummary);
  }

  public Result<AdmissionOfferSummary> offers(UUID owner, Map<String, String> params) {
    var args = new HashMap<String, Object>();
    args.put("owner", owner);
    String scope =
        "from AdmissionOffer r where r.application.applicant.userId=:owner and r.deletedAt is null"
            + " and r.sentAt is not null";
    if (params.containsKey("applicationId")) {
      scope += " and r.application.id=:application";
      args.put("application", UUID.fromString(params.get("applicationId")));
    }
    return page(
        AdmissionOffer.class,
        params,
        scope,
        args,
        columns("offerNumber programmeCode programmeName status createdAt"),
        "r.createdAt desc",
        selection::offerSummary);
  }

  public Result<AdmissionRequirementSetSummary> requirements(Map<String, String> params) {
    String scope =
        "from AdmissionRequirementSet r left join ApplicationTypeProgrammeMapping m on"
            + " m.applicationType=r.applicationType and m.programmeId=r.programmeId and m.deletedAt"
            + " is null where r.deletedAt is null";
    var args = new HashMap<String, Object>();
    if (params.containsKey("academicYearId")) {
      var intakeIds =
          academic.getIntakeIdsForAcademicYear(UUID.fromString(params.get("academicYearId")));
      scope += " and (r.intakeId is null or r.intakeId in :intakes)";
      args.put("intakes", intakeIds);
    }
    if (params.containsKey("applicationTypeId")) {
      scope += " and r.applicationType.id=:route";
      args.put("route", UUID.fromString(params.get("applicationTypeId")));
    }
    if (params.containsKey("programmeId")) {
      scope += " and r.programmeId=:programme";
      args.put("programme", UUID.fromString(params.get("programmeId")));
    }
    if (params.containsKey("status")) {
      scope += " and r.status=:status";
      args.put("status", RequirementSetStatus.valueOf(params.get("status")));
    }
    var fields = columns("versionCode effectiveFrom effectiveTo minimumTotalPoints status");
    fields.put("programme", List.of("m.programmeCode", "m.programmeName"));
    fields.put("applicationType", List.of("r.applicationType.name", "r.applicationType.code"));
    return page(
        AdmissionRequirementSet.class,
        params,
        scope,
        args,
        fields,
        "r.effectiveFrom desc",
        selection::requirementSetSummary);
  }

  public Result<SubjectReferenceOption> subjects(Map<String, String> params, boolean activeOnly) {
    String scope = "from AdmissionSubject r where r.deletedAt is null";
    var args = new HashMap<String, Object>();
    if (activeOnly) scope += " and r.active=true";
    if (params.containsKey("level")) {
      scope += " and r.level=:level";
      args.put("level", SubjectLevel.valueOf(params.get("level")));
    }
    return page(
        AdmissionSubject.class,
        params,
        scope,
        args,
        columns(
            "code name subjectGroupCode scienceSubject mathematicsSubject englishSubject active"),
        "r.name",
        reference::subjectOption);
  }

  public Result<GradeReferenceOption> grades(Map<String, String> params) {
    var args = new HashMap<String, Object>();
    args.put("today", LocalDate.now(clock));
    String scope =
        "from GradingScaleValue r where r.deletedAt is null and"
            + " r.gradingScale.effectiveFrom<=:today and (r.gradingScale.effectiveTo is null or"
            + " r.gradingScale.effectiveTo>=:today)";
    if (params.containsKey("level")) {
      scope += " and r.gradingScale.level=:level";
      args.put("level", QualificationLevel.valueOf(params.get("level")));
    }
    return page(
        GradingScaleValue.class,
        params,
        scope,
        args,
        columns("grade points pass sortOrder"),
        "r.sortOrder",
        reference::gradeOption);
  }

  public Result<QualificationReferenceDataService.ExamBodyOption> managedExamBodies(
      Map<String, String> params) {
    return page(
        ExamBody.class,
        params,
        "from ExamBody r where r.deletedAt is null",
        Map.of(),
        columns("code name active"),
        "r.name",
        QualificationReferenceDataService.ExamBodyOption::from);
  }

  public Result<ReferenceOption> examBodies(Map<String, String> params) {
    String scope = "from ExamBody r where r.deletedAt is null and r.active=true";
    var args = new HashMap<String, Object>();
    if (params.containsKey("code")) {
      scope += " and upper(r.code)=:code";
      args.put("code", params.get("code").toUpperCase(Locale.ROOT));
    }
    return page(
        ExamBody.class,
        params,
        scope,
        args,
        columns("code name"),
        "r.name",
        r -> new ReferenceOption(r.getId(), r.getCode(), r.getName(), null));
  }
}
