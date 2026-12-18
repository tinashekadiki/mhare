package zw.ac.uz.emhare.academicsetup.application;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicModule;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnit;
import zw.ac.uz.emhare.academicsetup.domain.model.Programme;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.AcademicModuleRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.AcademicUnitRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.ProgrammeRepository;
import zw.ac.uz.emhare.academicsetup.integration.AcademicUnitUsageClient;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

/** Cascades deletion within the unit's academic catalogue. @author Tinashe K */
@Service
public class AcademicUnitDeletionService {
  private final AcademicUnitRepository units;
  private final ProgrammeRepository programmes;
  private final AcademicModuleRepository modules;
  private final EmhareCurrentUserResolver users;
  private final Clock clock;
  private final AcademicUnitUsageClient usage;

  public AcademicUnitDeletionService(
      AcademicUnitRepository units,
      ProgrammeRepository programmes,
      AcademicModuleRepository modules,
      EmhareCurrentUserResolver users,
      Clock clock,
      AcademicUnitUsageClient usage) {
    this.usage = usage;
    this.units = units;
    this.programmes = programmes;
    this.modules = modules;
    this.users = users;
    this.clock = clock;
  }

  public record Impact(int childUnits, int programmes, int modules, String revision) {}

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Impact preview(UUID rootId) {
    List<UUID> unitIds = branchIds(rootId);
    return affectedRecords(unitIds, units.findAllByIdInAndDeletedAtIsNullOrderById(unitIds))
        .impact();
  }

  @Transactional
  public void delete(UUID rootId, String expectedRevision) {
    List<UUID> unitIds = branchIds(rootId);
    List<AcademicUnit> lockedUnits = units.lockCurrentBranch(unitIds);
    if (!unitIds.equals(units.findCurrentBranchIds(rootId))) {
      throw changedImpact();
    }
    AffectedRecords records = affectedRecords(unitIds, lockedUnits);
    if (!records.impact().revision().equals(expectedRevision)) {
      throw changedImpact();
    }
    UUID actor = users.requireCurrentUser().auditUserId();
    var deletedAt = clock.instant();
    records.records().forEach(record -> record.markDeleted(actor, deletedAt));
  }

  @Transactional
  public void purge(UUID id, long expectedVersion, String authorization) {
    AcademicUnit unit = units.requireDeleted(id, expectedVersion);
    if (unit.getParent() != null) {
      throw new IllegalStateException("This unit is related to a parent academic unit.");
    }
    if (units.hasRelatedRecords(id)) {
      throw new IllegalStateException(
          "This unit has related child units, programmes or Modules, including deleted records.");
    }
    usage.requireUnreferenced(id, authorization);
    units.delete(unit);
    units.flush();
  }

  private List<UUID> branchIds(UUID rootId) {
    List<UUID> ids = units.findCurrentBranchIds(rootId);
    if (ids.isEmpty()) {
      throw new IllegalArgumentException("Academic unit was not found.");
    }
    return ids;
  }

  private AffectedRecords affectedRecords(List<UUID> unitIds, List<AcademicUnit> branch) {
    return new AffectedRecords(
        branch,
        programmes.findAllByOwningAcademicUnitIdInOrderById(unitIds),
        modules.findAllByOwningAcademicUnitIdInOrderById(unitIds));
  }

  private static IllegalStateException changedImpact() {
    return new IllegalStateException(
        "The academic unit or its related records changed. Review the updated deletion counts and"
            + " try again.");
  }

  private record AffectedRecords(
      List<AcademicUnit> units, List<Programme> programmes, List<AcademicModule> modules) {
    Stream<AuditableEntity> records() {
      return Stream.<List<? extends AuditableEntity>>of(units, programmes, modules)
          .flatMap(List::stream);
    }

    Impact impact() {
      String revisions =
          records()
              .map(record -> record.getId() + ":" + record.getVersion())
              .collect(Collectors.joining(","));
      return new Impact(
          units.size() - 1, programmes.size(), modules.size(), DigestUtils.sha256Hex(revisions));
    }
  }
}
