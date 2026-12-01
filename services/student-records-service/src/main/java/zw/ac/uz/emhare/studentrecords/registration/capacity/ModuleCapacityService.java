package zw.ac.uz.emhare.studentrecords.registration.capacity;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.studentrecords.registration.AcademicRegistrationCatalogueClient.RegistrationModuleOption;
import zw.ac.uz.emhare.studentrecords.registration.amendment.domain.model.RegistrationAmendment;
import zw.ac.uz.emhare.studentrecords.registration.capacity.domain.model.ModuleCapacityAllocation;
import zw.ac.uz.emhare.studentrecords.registration.capacity.domain.model.ModuleCapacityProjection;
import zw.ac.uz.emhare.studentrecords.registration.capacity.infrastructure.persistence.ModuleCapacityAllocationRepository;
import zw.ac.uz.emhare.studentrecords.registration.capacity.infrastructure.persistence.ModuleCapacityProjectionRepository;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationModule;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationSession;
import zw.ac.uz.emhare.studentrecords.registration.governance.RegistrationOverrideService;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationOverride;

/** Concurrency-safe Module capacity projection and allocation. @author Tinashe K */
@Service
public class ModuleCapacityService {
  public static final String CAPACITY_RULE = "MODULE_CAPACITY";
  private static final Collection<ModuleCapacityAllocation.Status> OCCUPIED_STATUSES =
      List.of(ModuleCapacityAllocation.Status.RESERVED, ModuleCapacityAllocation.Status.CONFIRMED);

  private final ModuleCapacityProjectionRepository projections;
  private final ModuleCapacityAllocationRepository allocations;
  private final Clock clock;
  private RegistrationOverrideService overrides;

  public ModuleCapacityService(
      ModuleCapacityProjectionRepository projections,
      ModuleCapacityAllocationRepository allocations,
      Clock clock) {
    this.projections = projections;
    this.allocations = allocations;
    this.clock = clock;
  }

  @Autowired
  void setRegistrationOverrideService(RegistrationOverrideService overrides) {
    this.overrides = overrides;
  }

  @Transactional
  public void reserve(RegistrationSession registration, List<RegistrationModule> modules) {
    reserve(registration, modules, null);
  }

  @Transactional
  public void reserve(
      RegistrationSession registration, List<RegistrationModule> modules, UUID actorUserId) {
    for (RegistrationModule module : modules) {
      ModuleCapacityProjection projection =
          projections
              .lockForAllocation(registration.getAcademicPeriodId(), module.getCurriculumModuleId())
              .orElse(null);
      if (projection == null) continue;
      RegistrationOverride override =
          capacityOverrideIfNeeded(
              registration, projection, module.getModuleId(), module.getModuleCode(), actorUserId);
      allocations.save(
          new ModuleCapacityAllocation(
              projection, registration, module, override, clock.instant()));
    }
  }

  @Transactional
  public void reserveAmendment(
      RegistrationSession registration,
      RegistrationAmendment amendment,
      List<RegistrationModuleOption> addedModules,
      UUID actorUserId) {
    for (RegistrationModuleOption option : addedModules) {
      ModuleCapacityProjection projection =
          projections
              .lockForAllocation(registration.getAcademicPeriodId(), option.curriculumModuleId())
              .orElse(null);
      if (projection == null) continue;
      RegistrationOverride override =
          capacityOverrideIfNeeded(
              registration, projection, option.moduleId(), option.moduleCode(), actorUserId);
      allocations.save(
          new ModuleCapacityAllocation(
              projection, registration, amendment, override, clock.instant()));
    }
  }

  @Transactional
  public void confirm(RegistrationSession registration) {
    for (ModuleCapacityAllocation allocation :
        allocations.findAllByRegistrationSessionIdAndDeletedAtIsNull(registration.getId())) {
      if (allocation.getRegistrationAmendment() == null
          && allocation.getStatus() == ModuleCapacityAllocation.Status.RESERVED) {
        allocation.confirm(clock.instant());
      }
    }
  }

  @Transactional
  public void confirmAmendment(RegistrationAmendment amendment) {
    for (ModuleCapacityAllocation allocation :
        allocations.findAllByRegistrationAmendmentIdAndDeletedAtIsNull(amendment.getId())) {
      if (allocation.getStatus() == ModuleCapacityAllocation.Status.RESERVED) {
        allocation.confirm(clock.instant());
      }
    }
  }

  @Transactional
  public void releaseAmendment(RegistrationAmendment amendment, String reason) {
    for (ModuleCapacityAllocation allocation :
        allocations.findAllByRegistrationAmendmentIdAndDeletedAtIsNull(amendment.getId())) {
      if (OCCUPIED_STATUSES.contains(allocation.getStatus())) {
        allocation.release(reason, clock.instant());
      }
    }
  }

  @Transactional
  public void releaseDroppedModules(
      RegistrationSession registration, Set<UUID> droppedCurriculumModuleIds, String reason) {
    if (droppedCurriculumModuleIds.isEmpty()) return;
    for (ModuleCapacityAllocation allocation :
        allocations.findAllByRegistrationSessionIdAndDeletedAtIsNull(registration.getId())) {
      if (droppedCurriculumModuleIds.contains(allocation.getProjection().getCurriculumModuleId())
          && OCCUPIED_STATUSES.contains(allocation.getStatus())) {
        allocation.release(reason, clock.instant());
      }
    }
  }

  private RegistrationOverride capacityOverrideIfNeeded(
      RegistrationSession registration,
      ModuleCapacityProjection projection,
      UUID moduleId,
      String moduleCode,
      UUID actorUserId) {
    long occupied =
        allocations.countByProjectionIdAndStatusInAndDeletedAtIsNull(
            projection.getId(), OCCUPIED_STATUSES);
    if (occupied < projection.getCapacityLimit()) return null;
    RegistrationOverride override =
        usableOverride(registration, moduleId)
            .orElseThrow(
                () ->
                    new IllegalStateException(
                        "Module "
                            + moduleCode
                            + " is full. Registry must independently approve a scoped, time-bound capacity override."));
    if (actorUserId == null) {
      throw new IllegalStateException(
          "A capacity override requires an authenticated completion actor.");
    }
    return overrides.consume(override.getId(), CAPACITY_RULE, moduleId, actorUserId);
  }

  private Optional<RegistrationOverride> usableOverride(
      RegistrationSession registration, UUID moduleId) {
    if (overrides == null) return Optional.empty();
    return overrides.findUsable(
        registration.getStudent().getId(),
        registration.getProgrammeEnrolment().getId(),
        registration.getAcademicPeriodId(),
        CAPACITY_RULE,
        moduleId);
  }

  @Transactional
  public ModuleCapacityProjection project(
      UUID periodId,
      UUID curriculumId,
      UUID moduleId,
      int limit,
      String source,
      long sourceVersion) {
    ModuleCapacityProjection projection =
        projections
            .findByAcademicPeriodIdAndCurriculumModuleIdAndDeletedAtIsNull(periodId, curriculumId)
            .orElseGet(
                () ->
                    new ModuleCapacityProjection(
                        periodId,
                        curriculumId,
                        moduleId,
                        limit,
                        source,
                        sourceVersion,
                        clock.instant()));
    if (projection.getId() != null) {
      projection.update(limit, source, sourceVersion, clock.instant());
    }
    return projections.save(projection);
  }
}
