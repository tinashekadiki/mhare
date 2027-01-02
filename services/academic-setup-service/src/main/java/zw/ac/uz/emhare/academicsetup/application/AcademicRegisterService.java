package zw.ac.uz.emhare.academicsetup.application;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.AcademicRegisterPage;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.IntakeProgrammeLevelSummary;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicSetupResponses.IntakeProgrammeSummary;
import zw.ac.uz.emhare.academicsetup.api.model.IntakeProgrammePageRequest;
import zw.ac.uz.emhare.common.persistence.DeletedRecords;

/** Read one page of scalar projections without materialising the catalogue. @author Tinashe K */
@Service
@Transactional(readOnly = true)
public class AcademicRegisterService {
  // Rank the complete hierarchy first. The outer query can then match a descendant even
  // when its parent was filtered out or is on the previous page.
  private static final String UNIT_TREE =
      """
      with Branch as (
        select root.id as unitId, lower(root.name) as unitName
        from AcademicUnit root where root.parent is null
        union all
        select child.id as unitId, lower(child.name) as unitName
        from AcademicUnit child join Branch b on child.parent.id = b.unitId
      ) search depth first by unitName, unitId set traversal
      """;

  private final EntityManager entityManager;

  private final Clock clock;

  public AcademicRegisterService(EntityManager entityManager, Clock clock) {
    this.clock = clock;
    this.entityManager = entityManager;
  }

  public AcademicRegisterPage read(String resource, Map<String, String> params, boolean lookup) {
    AcademicRegister register = AcademicRegister.resource(resource);
    var query =
        new AcademicRegisterQuery(
            register, params, lookup, LocalDate.now(clock.withZone(ZoneId.of("Africa/Harare"))));
    if ("programmeVersions".equals(resource) && !params.containsKey("programmeId")) {
      requirePermission(
          Set.of(
              "ROLE_system-admin",
              "PERM_ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE",
              "PERM_ACADEMIC_SETUP_PROGRAMME_VERSION_APPROVE",
              "PERM_ACADEMIC_SETUP_PROGRAMME_VERSION_RETIRE",
              "PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
              "PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_UPDATE",
              "PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_DELETE",
              "PERM_ACADEMIC_SETUP_CURRICULUM_MODULE_USAGE_READ"));
    }
    if (Set.of("registrationRequirements", "registrationOfferings").contains(resource)) {
      requirePermission(Set.of("PERM_ACADEMIC_REGISTRATION_RULE_READ"));
    }
    if (query.deleted()) {
      requireArchiveAccess(resource);
      return DeletedRecords.include(entityManager, () -> page(register, query, params, lookup));
    }
    return page(register, query, params, lookup);
  }

  public AcademicRegisterPage intakeProgrammes(IntakeProgrammePageRequest request) {
    var register = AcademicRegister.resource("programmes");
    var params =
        Map.of(
            "programmeLevelIds",
            request.programmeLevelIds().stream()
                .map(UUID::toString)
                .collect(Collectors.joining(",")),
            "status",
            "ACTIVE",
            "page",
            String.valueOf(request.page()),
            "size",
            String.valueOf(request.size()),
            "search",
            request.search());
    var query = new AcademicRegisterQuery(register, params, true, LocalDate.now(clock));
    query.restrictProgrammes(request.programmeIds());
    return page(register, query, params, true);
  }

  private static void requireArchiveAccess(String resource) {
    var permissions =
        switch (resource) {
          case "academicUnits" -> Set.of("UNIT_CREATE", "UNIT_UPDATE", "UNIT_DELETE");
          case "programmes" -> Set.of("PROGRAMME_READ");
          case "modules" -> Set.of("MODULE_READ");
          case "curriculumModules" ->
              Set.of(
                  "CURRICULUM_MODULE_CREATE",
                  "CURRICULUM_MODULE_UPDATE",
                  "CURRICULUM_MODULE_DELETE",
                  "CURRICULUM_MODULE_USAGE_READ");
          default ->
              throw new IllegalArgumentException(
                  "Deleted records are not available for this register.");
        };
    requirePermission(
        permissions.stream()
            .map(permission -> "PERM_ACADEMIC_SETUP_" + permission)
            .collect(Collectors.toSet()));
  }

  private static void requirePermission(Set<String> permissions) {
    var authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null
        || authentication.getAuthorities().stream()
            .noneMatch(authority -> permissions.contains(authority.getAuthority()))) {
      throw new AccessDeniedException("Permission to view these academic records is required.");
    }
  }

  private AcademicRegisterPage page(
      AcademicRegister register,
      AcademicRegisterQuery query,
      Map<String, String> params,
      boolean lookup) {
    long total =
        query
            .bindAll(entityManager.createQuery("select count(e)" + query.from(), Long.class))
            .getSingleResult();
    List<String> columns = register.columns(lookup);
    String selection = columns.stream().map(register::column).collect(Collectors.joining(", "));
    boolean tree =
        register.entity().equals("AcademicUnit")
            && !lookup
            && !query.deleted()
            && !params.containsKey("sort")
            && !params.containsKey("parentId")
            && !params.containsKey("id");
    String statement =
        tree
            ? UNIT_TREE
                + "select "
                + selection
                + query.from(" left join Branch branch on branch.unitId = e.id")
                + " order by branch.traversal, e.id"
            : "select " + selection + query.from() + query.orderBy();
    var rows = query.rows(entityManager.createQuery(statement, Object[].class));
    var items =
        rows.stream()
            .map(
                values -> {
                  Map<String, Object> row = new LinkedHashMap<>();
                  for (int index = 0; index < columns.size(); index++)
                    row.put(columns.get(index), values[index]);
                  if (query.deleted()) row.put("deleted", true);
                  if (!lookup
                      && register.entity().equals("AcademicUnit")
                      && params.containsKey("id")) addUnitDetails(row);
                  if (!lookup && register.entity().equals("Intake"))
                    addIntakeTargets(row, params.containsKey("id"));
                  return row;
                })
            .toList();
    if (!lookup
        && register.entity().equals("CurriculumModule")
        && !params.containsKey("registrationPeriodId")) {
      var totals =
          entityManager
              .createQuery(
                  """
                  select count(c), coalesce(sum(c.creditValue),0) from CurriculumModule c
                  where c.programmeVersion.id = :versionId and c.deletedAt is
                  """
                      + (query.deleted() ? "not null" : "null"),
                  Object[].class)
              .setParameter("versionId", UUID.fromString(params.get("programmeVersionId").strip()))
              .getSingleResult();
      return new AcademicRegisterPage(items, total, (Long) totals[0], (BigDecimal) totals[1]);
    }
    return new AcademicRegisterPage(items, total, null, null);
  }

  private void addUnitDetails(Map<String, Object> row) {
    var details =
        entityManager
            .createQuery(
                """
select childType.id, childType.name, (u.academicUnitType.leafAllowed = true and u.academicUnitType.status = ACTIVE),
  exists(select 1 from AcademicUnit child where child.parent = u and child.deletedAt is null),
  exists(select 1 from Programme p where p.owningAcademicUnit = u and p.deletedAt is null),
  exists(select 1 from AcademicModule m where m.owningAcademicUnit = u and m.deletedAt is null)
from AcademicUnit u left join AcademicUnitType childType
  on childType.levelOrder = u.academicUnitType.levelOrder + 1 and childType.status = ACTIVE
where u.id = :id
""",
                Object[].class)
            .setParameter("id", row.get("id"))
            .getSingleResult();
    boolean active = "ACTIVE".equals(row.get("status").toString()) && !row.containsKey("deleted");
    row.put("childTypeId", details[0]);
    row.put("childTypeName", details[1]);
    row.put("hasChildren", details[3]);
    row.put("eligibleOwner", active && (boolean) details[2] && !(boolean) details[3]);
    row.put(
        "eligibleParent",
        active && details[0] != null && !(boolean) details[4] && !(boolean) details[5]);
  }

  // A single editable intake has at most 100 level targets and 500 explicit programme targets.
  private void addIntakeTargets(Map<String, Object> row, boolean detail) {
    row.put(
        "allProgrammesInSelectedLevels", Long.valueOf(0).equals(row.get("specificProgrammeCount")));
    row.put(
        "programmeLevels",
        detail
            ? entityManager
                .createQuery(
                    """
select l.id, l.code, l.name from IntakeProgrammeLevelTarget t join t.programmeLevel l
where t.intake.id = :id order by l.sortOrder, l.name, l.id
""",
                    IntakeProgrammeLevelSummary.class)
                .setParameter("id", row.get("id"))
                .setMaxResults(100)
                .getResultList()
            : List.of());
    row.put(
        "specificProgrammes",
        detail
            ? entityManager
                .createQuery(
                    """
                    select p.id, p.code, p.name, p.programmeLevel.id, p.programmeLevel.name
                    from IntakeProgrammeTarget t join t.programme p
                    where t.intake.id = :id order by p.code,p.id
                    """,
                    IntakeProgrammeSummary.class)
                .setParameter("id", row.get("id"))
                .setMaxResults(500)
                .getResultList()
            : List.of());
  }
}
