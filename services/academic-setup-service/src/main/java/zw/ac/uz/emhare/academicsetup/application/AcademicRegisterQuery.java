package zw.ac.uz.emhare.academicsetup.application;

import jakarta.persistence.TypedQuery;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** A single set of bound predicates for both the row query and filtered count. @author Tinashe K */
final class AcademicRegisterQuery {
  private static final Set<String> CONTROLS =
      Set.of("page", "size", "sort", "direction", "search", "deleted", "recommended");
  private final List<String> predicates = new ArrayList<>();
  private final Map<String, Object> bindings = new LinkedHashMap<>();
  private final AcademicRegister register;
  private final int offset;
  private final int size;
  private final String order;
  private final boolean deleted;

  AcademicRegisterQuery(
      AcademicRegister register, Map<String, String> params, boolean lookup, LocalDate today) {
    this.register = register;
    this.size = Integer.parseInt(params.getOrDefault("size", "25"));
    long page = Integer.parseInt(params.getOrDefault("page", "0"));
    if (size < 1 || size > 100 || page < 0 || page * size > Integer.MAX_VALUE) {
      throw new IllegalArgumentException("Use a zero-based page and between 1 and 100 rows.");
    }
    this.offset = (int) (page * size);
    this.order = orderBy(params);
    this.deleted = flag(params, "deleted");
    predicates.add("e.deletedAt is " + (deleted ? "not null" : "null"));
    switch (register.entity()) {
      case "ProgrammeVersion" -> {
        if (lookup || params.containsKey("versionTab")) require(params, "programmeId");
        versionScope(params, today);
      }
      case "CurriculumModule", "CurriculumModuleRequirement" ->
          require(params, "programmeVersionId");
      case "ModuleOfferingPolicy" -> {
        require(params, "programmeVersionId");
        require(params, "academicPeriodId");
      }
      case "AcademicUnit" -> unitEligibility(params);
      default -> {}
    }
    var search = params.getOrDefault("search", "").strip();
    if (!search.isEmpty()) {
      var searchColumns = lookup ? List.of("code", "name") : register.columns(false);
      String parameter = bind(pattern(search));
      predicates.add(
          searchColumns.stream()
              .filter(
                  key ->
                      !key.endsWith("Id") && !Set.of("id", "version", "changeReason").contains(key))
              .map(register::filterColumn)
              .distinct()
              .map(column -> matches(column, parameter))
              .collect(Collectors.joining(" or ", "(", ")")));
    }
    params.forEach(
        (key, value) -> {
          if (!CONTROLS.contains(key)) scope(key, value.strip(), params, today);
        });
  }

  private String orderBy(Map<String, String> params) {
    String direction = params.getOrDefault("direction", "asc");
    if (!Set.of("asc", "desc").contains(direction))
      throw new IllegalArgumentException("Invalid sort direction.");
    if (flag(params, "recommended")) {
      requireResource("AcademicPeriod");
      return "case when e.status = OPEN and current_date between e.startDate and e.endDate then 0"
          + " when e.status = OPEN then 1 else 2 end, e.startDate desc";
    }
    return params.containsKey("sort")
        ? register.column(params.get("sort")) + " " + direction
        : register.defaultOrder();
  }

  private void versionScope(Map<String, String> params, LocalDate today) {
    String tab = params.get("versionTab");
    if (tab == null) return;
    if (tab.equals("draft")) {
      predicates.add("e.status = DRAFT");
      return;
    }
    String date = bind(today);
    String active =
        "(e.status = APPROVED and e.effectiveFrom <= "
            + date
            + " and (e.effectiveTo is null or e.effectiveTo >= "
            + date
            + "))";
    predicates.add(
        switch (tab) {
          case "active" -> active;
          case "inactive" -> "e.status <> DRAFT and not " + active;
          default ->
              throw new IllegalArgumentException(
                  "Use active, draft or inactive for the version tab.");
        });
  }

  private void unitEligibility(Map<String, String> params) {
    if (flag(params, "eligibleOwner")) {
      predicates.add(
          "e.status = ACTIVE and e.academicUnitType.status = ACTIVE and"
              + " e.academicUnitType.leafAllowed = true");
      predicates.add("not exists (select 1 from AcademicUnit child where child.parent = e)");
    }
    if (flag(params, "eligibleParent")) {
      require(params, "levelOrder");
      predicates.add("e.status = ACTIVE");
      predicates.add("not exists (select 1 from Programme p where p.owningAcademicUnit = e)");
      predicates.add("not exists (select 1 from AcademicModule m where m.owningAcademicUnit = e)");
    }
  }

  private void scope(String key, String value, Map<String, String> params, LocalDate today) {
    if (key.startsWith("filter.")) {
      predicates.add(matches(register.filterColumn(key.substring(7)), bind(pattern(value))));
      return;
    }
    switch (key) {
      case "openForApplications" -> {
        requireResource("Intake");
        if (flag(params, key))
          predicates.add(
              "e.status=OPEN and e.academicYear.status=OPEN and "
                  + bind(today)
                  + " between e.startsOn and e.endsOn");
      }
      case "offeredIn" -> {
        requireResource("Programme");
        predicates.add(
            "exists(select 1 from Programme p, Intake r where r.id="
                + bind(UUID.fromString(value))
                + " and p=e and exists(select 1 from IntakeProgrammeLevelTarget l where l.intake=r)"
                + " and "
                + OpenIntakeLookup.ELIGIBLE
                + ")");
      }
      case "id",
              "parentId",
              "academicYearId",
              "academicPeriodId",
              "academicPeriodTypeId",
              "programmeLevelId",
              "programmeTypeId",
              "academicUnitTypeId",
              "programmeVersionId",
              "programmeId",
              "moduleId",
              "owningAcademicUnitId" ->
          predicates.add(register.column(key) + " = " + bind(UUID.fromString(value)));
      case "periodNumber" -> {
        int period = Integer.parseInt(value);
        if (period < 1)
          throw new IllegalArgumentException("Programme period number must be at least one.");
        predicates.add(register.column("periodNumber") + " = " + bind(period));
      }
      case "registrationPeriodId" -> {
        requireResource("CurriculumModule");
        require(params, "periodNumber");
        predicates.add(
            "exists (select 1 from AcademicPeriod p where p.id = "
                + bind(UUID.fromString(value))
                + " and p.status = OPEN)");
        predicates.add(
            "e.programmeVersion.status = APPROVED and e.programmeVersion.programme.status ="
                + " ACTIVE");
      }
      case "ownerId" ->
          predicates.add(
              register.column("owningAcademicUnitId") + " = " + bind(UUID.fromString(value)));
      case "excludeId" -> predicates.add("e.id <> " + bind(UUID.fromString(value)));
      case "versionTab" -> requireResource("ProgrammeVersion");
      case "code" ->
          predicates.add(
              "upper(" + register.column("code") + ") = " + bind(value.toUpperCase(Locale.ROOT)));
      case "codes" -> {
        var codes =
            Arrays.stream(value.split(",", -1))
                .map(String::strip)
                .map(text -> text.toUpperCase(Locale.ROOT))
                .toList();
        if (codes.size() > 100 || codes.contains(""))
          throw new IllegalArgumentException("Supply 1 to 100 codes.");
        predicates.add("upper(" + register.column("code") + ") in " + bind(codes));
      }
      case "ids", "programmeLevelIds", "excludeIds" -> {
        String field = register.column(key.equals("programmeLevelIds") ? "programmeLevelId" : "id");
        String[] ids = value.split(",", -1);
        if (ids.length > 100)
          throw new IllegalArgumentException("At most 100 identifiers can be requested.");
        predicates.add(
            field
                + (key.equals("excludeIds") ? " not in " : " in ")
                + bind(Arrays.stream(ids).map(String::strip).map(UUID::fromString).toList()));
      }
      case "status", "excludeStatus" -> {
        String column = register.column("status");
        predicates.add(
            "cast("
                + column
                + " as String)"
                + (key.equals("status") ? " = " : " <> ")
                + bind(value.toUpperCase(Locale.ROOT)));
      }
      case "eligibleParent", "eligibleOwner" -> requireResource("AcademicUnit");
      case "levelOrder" -> {
        int level = Integer.parseInt(value) - (flag(params, "eligibleParent") ? 1 : 0);
        predicates.add(register.column("levelOrder") + " = " + bind(level));
      }
      case "leafAllowed" -> predicates.add(register.column(key) + " = " + bind(flag(params, key)));
      case "availableForVersionId" -> {
        requireResource("AcademicModule");
        predicates.add(
            "e.status = ACTIVE and not exists (select 1 from CurriculumModule c where"
                + " c.academicModule = e and c.programmeVersion.id = "
                + bind(UUID.fromString(value))
                + ")");
      }
      default ->
          throw new IllegalArgumentException("Unsupported academic register parameter: " + key);
    }
  }

  private static void require(Map<String, String> params, String key) {
    if (!params.containsKey(key))
      throw new IllegalArgumentException("Missing required scope: " + key);
  }

  private void requireResource(String entity) {
    if (!entity.equals(register.entity()))
      throw new IllegalArgumentException("Invalid scope for this register.");
  }

  private static boolean flag(Map<String, String> params, String key) {
    return switch (params.getOrDefault(key, "false")) {
      case "true" -> true;
      case "false" -> false;
      default -> throw new IllegalArgumentException("Use true or false for " + key);
    };
  }

  private static String pattern(String text) {
    if (text.length() > 250)
      throw new IllegalArgumentException("Search text may not exceed 250 characters.");
    return "%"
        + text.toLowerCase(Locale.ROOT).replace("!", "!!").replace("%", "!%").replace("_", "!_")
        + "%";
  }

  private static String matches(String expression, String parameter) {
    return "lower(cast(" + expression + " as String)) like " + parameter + " escape '!'";
  }

  private String bind(Object value) {
    String name = "param" + bindings.size();
    bindings.put(name, value);
    return ":" + name;
  }

  void restrictProgrammes(List<UUID> programmeIds) {
    if (!programmeIds.isEmpty()) predicates.add("e.id in " + bind(programmeIds));
  }

  boolean deleted() {
    return deleted;
  }

  String from() {
    return from("");
  }

  String from(String scopeJoin) {
    String joins = register.entity().equals("AcademicUnit") ? " left join e.parent parentUnit" : "";
    return " from "
        + register.entity()
        + " e"
        + scopeJoin
        + joins
        + " where "
        + String.join(" and ", predicates);
  }

  String orderBy() {
    return " order by " + order + ", e.id";
  }

  <T> TypedQuery<T> bindAll(TypedQuery<T> query) {
    bindings.forEach(query::setParameter);
    return query;
  }

  List<Object[]> rows(TypedQuery<Object[]> query) {
    return bindAll(query).setFirstResult(offset).setMaxResults(size).getResultList();
  }
}
