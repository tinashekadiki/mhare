package zw.ac.uz.emhare.coreidentity.rbac;

import jakarta.persistence.EntityManager;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.DeletedRecords;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.coreidentity.CoreRegisterPage;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.*;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class CoreAccessRegister {
  private final RegisterReader reader;
  private final EntityManager manager;

  public CoreAccessRegister(RegisterReader reader, EntityManager manager) {
    this.reader = reader;
    this.manager = manager;
  }

  public CoreRegisterPage<RoleSummary> roles(Map<String, String> params) {
    return read(
        Role.class,
        fields("code", "name", "scope", "systemManaged"),
        "r.name",
        params,
        null,
        null,
        false,
        false,
        RoleSummary::from);
  }

  public CoreRegisterPage<PermissionSummary> permissions(Map<String, String> params) {
    return read(
        Permission.class,
        fields("code", "name", "description", "category"),
        "r.name",
        params,
        null,
        null,
        false,
        false,
        PermissionSummary::from);
  }

  public CoreRegisterPage<RolePermissionSummary> grants(Map<String, String> params) {
    return read(
        RolePermission.class,
        Map.of(
            "permissionName",
            List.of("r.permission.name"),
            "permissionCode",
            List.of("r.permission.code"),
            "category",
            List.of("r.permission.category")),
        "r.permission.name",
        params,
        "role",
        "roleId",
        false,
        false,
        RolePermissionSummary::from);
  }

  public List<PermissionCategory> accessAreas(UUID roleId) {
    return manager
        .createQuery(
            "select distinct r.permission.category from RolePermission r where r.deletedAt is null"
                + " and r.role.id = :roleId order by r.permission.category",
            PermissionCategory.class)
        .setParameter("roleId", roleId)
        .getResultList();
  }

  public CoreRegisterPage<UserRoleAssignmentSummary> assignments(Map<String, String> params) {
    var fields = fields("startsAt", "endsAt");
    fields.put("roleName", List.of("r.role.name"));
    fields.put("roleCode", List.of("r.role.code"));
    fields.put(
        "academicUnitName",
        List.of("coalesce(cast(r.academicUnitId as string),'Institution-wide')"));
    return read(
        UserRoleAssignment.class,
        fields,
        "r.startsAt desc",
        params,
        "user",
        "userId",
        false,
        false,
        UserRoleAssignmentSummary::from);
  }

  public CoreRegisterPage<CountrySummary> countries(Map<String, String> params) {
    return read(
        Country.class,
        fields("iso2Code", "iso3Code", "name", "nationalityName"),
        "r.name",
        params,
        null,
        null,
        true,
        false,
        CountrySummary::from);
  }

  public enum ApplicantDataset {
    TITLES,
    GENDERS,
    MARITAL_STATUSES,
    APPLICANT_CATEGORIES,
    DISABILITY_STATUSES,
    NEXT_OF_KIN_RELATIONSHIPS
  }

  // Admissions stores the stable code, not the reference row UUID.
  public record ApplicantOption(String id, String name) {}

  public CoreRegisterPage<ApplicantOption> applicantOptions(
      ApplicantDataset dataset, Map<String, String> params) {
    var bindings = new HashMap<String, Object>();
    bindings.put("dataset", dataset.name());
    var scope =
        new StringBuilder(
            "from LookupValue r where r.deletedAt is null and r.active = true"
                + " and r.lookupSet.deletedAt is null and r.lookupSet.code = :dataset");
    if (params.containsKey("id")) {
      scope.append(" and r.code = :id");
      bindings.put("id", params.get("id"));
    }
    if (params.containsKey("ids")) {
      var codes = params.get("ids").split(",", -1);
      if (codes.length > 100) throw new IllegalArgumentException("Select up to 100 records.");
      scope.append(" and r.code in :ids");
      bindings.put("ids", List.of(codes));
    }
    return CoreRegisterPage.from(
        reader.read(
            LookupValue.class,
            scope.toString(),
            bindings,
            fields("code", "name"),
            "r.sortOrder, r.name",
            params,
            CoreRegisterPage.request(params)),
        row -> new ApplicantOption(row.getCode(), row.getName()));
  }

  public record CountryOption(
      String id,
      String code,
      String name,
      String iso2Code,
      String iso3Code,
      String nationalityName) {}

  public CoreRegisterPage<CountryOption> countryOptions(Map<String, String> params) {
    boolean byCode = "true".equals(params.get("byCode"));
    var fields = fields("iso2Code", "iso3Code", "name", "nationalityName");
    fields.put("code", List.of("r.iso2Code"));
    return read(
        Country.class,
        fields,
        "r.name",
        params,
        null,
        null,
        false,
        byCode,
        country ->
            new CountryOption(
                byCode ? country.getIso2Code() : country.getId().toString(),
                country.getIso2Code(),
                country.getName(),
                country.getIso2Code(),
                country.getIso3Code(),
                country.getNationalityName()));
  }

  public CoreRegisterPage<LookupSetSummary> lookupSets(Map<String, String> params) {
    return read(
        LookupSet.class,
        fields("code", "name", "description"),
        "r.name",
        params,
        null,
        null,
        true,
        false,
        LookupSetSummary::from);
  }

  public CoreRegisterPage<LookupValueSummary> lookupValues(Map<String, String> params) {
    return read(
        LookupValue.class,
        fields("code", "name", "sortOrder", "active"),
        "r.sortOrder, r.name",
        params,
        "lookupSet",
        "lookupSetId",
        true,
        false,
        LookupValueSummary::from);
  }

  private static Map<String, List<String>> fields(String... keys) {
    var map = new HashMap<String, List<String>>();
    for (String key : keys) map.put(key, List.of("r." + key));
    return map;
  }

  private <T, R> CoreRegisterPage<R> read(
      Class<T> type,
      Map<String, List<String>> fields,
      String sort,
      Map<String, String> params,
      String parent,
      String parentKey,
      boolean archive,
      boolean byCode,
      Function<T, R> project) {
    boolean deleted = archive && "true".equals(params.get("deleted"));
    var page = CoreRegisterPage.request(params);
    var bindings = new HashMap<String, Object>();
    var scope =
        new StringBuilder(
            "from "
                + type.getSimpleName()
                + " r where r.deletedAt is "
                + (deleted ? "not null" : "null"));
    if (parent != null) {
      String id = params.get(parentKey);
      if (id == null) throw new IllegalArgumentException("Select a " + parent + " first.");
      scope.append(" and r." + parent + ".id = :" + parentKey);
      bindings.put(parentKey, UUID.fromString(id));
    }
    if (type == UserRoleAssignment.class && "true".equals(params.get("current")))
      scope.append(" and r.endsAt is null");
    if (type == LookupSet.class && "true".equals(params.get("standard"))) {
      scope.append(" and r.code in :standardCodes");
      bindings.put("standardCodes", LookupSet.STANDARD_CODES);
    }
    if (type == Country.class) {
      for (String key : List.of("iso2Code", "iso3Code")) {
        if (params.containsKey(key)) {
          scope.append(" and r." + key + " = :" + key);
          bindings.put(key, params.get(key).toUpperCase(Locale.ROOT));
        }
      }
    }
    String identity = byCode ? "r.iso2Code" : "r.id";
    if (params.containsKey("id")) {
      scope.append(" and " + identity + " = :id");
      bindings.put("id", byCode ? params.get("id") : UUID.fromString(params.get("id")));
    }
    if (params.containsKey("ids")) {
      var ids = params.get("ids").split(",", -1);
      if (ids.length > 100) throw new IllegalArgumentException("Select up to 100 records.");
      scope.append(" and " + identity + " in :ids");
      bindings.put(
          "ids", byCode ? List.of(ids) : Arrays.stream(ids).map(UUID::fromString).toList());
    }
    Supplier<CoreRegisterPage<R>> execute =
        () ->
            CoreRegisterPage.from(
                reader.read(type, scope.toString(), bindings, fields, sort, params, page), project);
    return deleted ? DeletedRecords.include(manager, execute) : execute.get();
  }
}
