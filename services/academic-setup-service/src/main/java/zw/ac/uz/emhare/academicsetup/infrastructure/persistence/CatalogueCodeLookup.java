package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.stereotype.Repository;
import zw.ac.uz.emhare.academicsetup.domain.model.*;

/** Natural keys used by staff catalogue files. @author Tinashe K */
@Repository
public class CatalogueCodeLookup {
  private final EntityManager entities;

  public CatalogueCodeLookup(EntityManager entities) {
    this.entities = entities;
  }

  public enum Register {
    UNITS,
    PROGRAMMES,
    MODULES
  }

  // Deleted records still reserve their codes. Include them regardless of the register filter.
  public Set<String> existingCodes(Register register, Set<String> codes) {
    if (codes.isEmpty()) return Set.of();
    String query =
        switch (register) {
          case UNITS -> "select upper(code) from academic_units where upper(code) in (:codes)";
          case PROGRAMMES -> "select upper(code) from programmes where upper(code) in (:codes)";
          case MODULES -> "select upper(code) from modules where upper(code) in (:codes)";
        };
    return new HashSet<>(
        entities
            .unwrap(org.hibernate.Session.class)
            .createNativeQuery(query, String.class)
            .setParameterList("codes", codes)
            .getResultList());
  }

  public Map<String, Programme> programmesForCorrection(List<String> codes) {
    var result = new HashMap<String, Programme>();
    entities
        .createQuery(
            "select p from Programme p join fetch p.owningAcademicUnit join fetch p.programmeType join fetch p.programmeLevel where p.deletedAt is null and upper(p.code) in :codes",
            Programme.class)
        .setParameter("codes", codes)
        .getResultList()
        .forEach(programme -> result.put(programme.getCode(), programme));
    return result;
  }

  public Optional<UUID> findId(Class<?> entity, String code) {
    return entities
        .createQuery(
            "select e.id from " + entity.getSimpleName() + " e where upper(e.code)=upper(:code)",
            UUID.class)
        .setParameter("code", code)
        .getResultList()
        .stream()
        .findFirst();
  }

  public UUID byCode(Class<?> entity, String code) {
    return findId(entity, code)
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "Unknown " + entity.getSimpleName() + " code: " + code));
  }

  public List<ProgrammeVersion> draftVersions(Set<String> programmes, LockModeType lock) {
    return entities
        .createQuery(
            "select v from ProgrammeVersion v join fetch v.programme p where upper(p.code) in :programmes and p.deletedAt is null and v.status=:draft order by v.id",
            ProgrammeVersion.class)
        .setLockMode(lock)
        .setParameter("programmes", programmes)
        .setParameter("draft", ProgrammeVersionStatus.DRAFT)
        .getResultList();
  }

  public List<AcademicModule> modules(Set<String> moduleCodes, LockModeType lock) {
    return entities
        .createQuery(
            "select m from AcademicModule m where upper(m.code) in :codes and m.deletedAt is null order by m.id",
            AcademicModule.class)
        .setLockMode(lock)
        .setParameter("codes", moduleCodes)
        .getResultList();
  }

  public record ReservedAllocation(UUID versionId, UUID moduleId, int sortOrder) {}

  // The two unique constraints also reserve the keys of soft-deleted allocations.
  public List<ReservedAllocation> reservedAllocations(List<UUID> versions) {
    if (versions.isEmpty()) return List.of();
    return entities
        .unwrap(org.hibernate.Session.class)
        .createNativeQuery(
            "select programme_version_id, module_id, sort_order from curriculum_modules where programme_version_id in (:versions)",
            Object[].class)
        .setParameterList("versions", versions)
        .getResultList()
        .stream()
        .map(row -> new ReservedAllocation((UUID) row[0], (UUID) row[1], (Integer) row[2]))
        .toList();
  }

  public UUID draftVersion(String programme, String version) {
    return entities
        .createQuery(
            "select v.id from ProgrammeVersion v where upper(v.programme.code)=upper(:programme) and upper(v.versionCode)=upper(:version) and v.status=:draft",
            UUID.class)
        .setParameter("programme", programme)
        .setParameter("version", version)
        .setParameter("draft", ProgrammeVersionStatus.DRAFT)
        .getResultList()
        .stream()
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "No draft curriculum version "
                        + version
                        + " for programme "
                        + programme
                        + "."));
  }
}
