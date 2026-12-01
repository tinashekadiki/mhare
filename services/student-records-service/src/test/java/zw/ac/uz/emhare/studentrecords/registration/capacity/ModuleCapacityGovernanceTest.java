package zw.ac.uz.emhare.studentrecords.registration.capacity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProfile;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentProgrammeEnrolment;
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

/**
 * @author Tinashe K
 */
class ModuleCapacityGovernanceTest {
  private static final Instant NOW = Instant.parse("2027-02-10T08:30:00Z");
  private ModuleCapacityProjectionRepository projections;
  private ModuleCapacityAllocationRepository allocations;
  private RegistrationOverrideService overrides;
  private ModuleCapacityService service;

  @BeforeEach
  void setUp() {
    projections = mock(ModuleCapacityProjectionRepository.class);
    allocations = mock(ModuleCapacityAllocationRepository.class);
    overrides = mock(RegistrationOverrideService.class);
    service = new ModuleCapacityService(projections, allocations, Clock.fixed(NOW, ZoneOffset.UTC));
    service.setRegistrationOverrideService(overrides);
    when(projections.save(any(ModuleCapacityProjection.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void reserve_shouldAllocateOnlyModulesWithAProjectedCapacity() {
    RegistrationSession registration = registration();
    RegistrationModule governed = module("CSC101");
    RegistrationModule ungoverned = module("CSC102");
    ModuleCapacityProjection projection = projection(governed.getCurriculumModuleId(), 2);
    when(projections.lockForAllocation(
            registration.getAcademicPeriodId(), governed.getCurriculumModuleId()))
        .thenReturn(Optional.of(projection));
    when(projections.lockForAllocation(
            registration.getAcademicPeriodId(), ungoverned.getCurriculumModuleId()))
        .thenReturn(Optional.empty());
    when(allocations.countByProjectionIdAndStatusInAndDeletedAtIsNull(
            projection.getId(),
            List.of(
                ModuleCapacityAllocation.Status.RESERVED,
                ModuleCapacityAllocation.Status.CONFIRMED)))
        .thenReturn(1L);

    service.reserve(registration, List.of(governed, ungoverned));

    ArgumentCaptor<ModuleCapacityAllocation> allocation =
        ArgumentCaptor.forClass(ModuleCapacityAllocation.class);
    verify(allocations).save(allocation.capture());
    assertEquals(governed, allocation.getValue().getRegistrationModule());
    assertEquals(ModuleCapacityAllocation.Status.RESERVED, allocation.getValue().getStatus());
    assertNull(allocation.getValue().getRegistrationOverride());
  }

  @Test
  void reserveAtCapacity_shouldRequireAndConsumeAnApprovedOverrideWithAnActor() {
    RegistrationSession registration = registration();
    RegistrationModule module = module("CSC201");
    ModuleCapacityProjection projection = projection(module.getCurriculumModuleId(), 1);
    RegistrationOverride usable = mock(RegistrationOverride.class);
    RegistrationOverride consumed = mock(RegistrationOverride.class);
    UUID overrideId = UUID.randomUUID();
    UUID actor = UUID.randomUUID();
    when(usable.getId()).thenReturn(overrideId);
    when(projections.lockForAllocation(
            registration.getAcademicPeriodId(), module.getCurriculumModuleId()))
        .thenReturn(Optional.of(projection));
    when(allocations.countByProjectionIdAndStatusInAndDeletedAtIsNull(
            org.mockito.ArgumentMatchers.eq(projection.getId()), anyCollection()))
        .thenReturn(1L);
    when(overrides.findUsable(
            registration.getStudent().getId(),
            registration.getProgrammeEnrolment().getId(),
            registration.getAcademicPeriodId(),
            ModuleCapacityService.CAPACITY_RULE,
            module.getModuleId()))
        .thenReturn(Optional.of(usable));

    assertEquals(
        "A capacity override requires an authenticated completion actor.",
        assertThrows(
                IllegalStateException.class, () -> service.reserve(registration, List.of(module)))
            .getMessage());

    when(overrides.consume(
            overrideId, ModuleCapacityService.CAPACITY_RULE, module.getModuleId(), actor))
        .thenReturn(consumed);
    service.reserve(registration, List.of(module), actor);

    ArgumentCaptor<ModuleCapacityAllocation> allocation =
        ArgumentCaptor.forClass(ModuleCapacityAllocation.class);
    verify(allocations).save(allocation.capture());
    assertEquals(consumed, allocation.getValue().getRegistrationOverride());
  }

  @Test
  void reserveAtCapacity_shouldFailClosedWithoutAnOverrideServiceOrUsableGrant() {
    RegistrationSession registration = registration();
    RegistrationModule module = module("CSC301");
    ModuleCapacityProjection projection = projection(module.getCurriculumModuleId(), 1);
    ModuleCapacityService serviceWithoutOverrides =
        new ModuleCapacityService(projections, allocations, Clock.fixed(NOW, ZoneOffset.UTC));
    when(projections.lockForAllocation(
            registration.getAcademicPeriodId(), module.getCurriculumModuleId()))
        .thenReturn(Optional.of(projection));
    when(allocations.countByProjectionIdAndStatusInAndDeletedAtIsNull(
            org.mockito.ArgumentMatchers.eq(projection.getId()), anyCollection()))
        .thenReturn(1L);

    assertEquals(
        "Module CSC301 is full. Registry must independently approve a scoped, time-bound capacity override.",
        assertThrows(
                IllegalStateException.class,
                () ->
                    serviceWithoutOverrides.reserve(
                        registration, List.of(module), UUID.randomUUID()))
            .getMessage());
    verify(allocations, never()).save(any());
  }

  @Test
  void amendmentAllocation_shouldReserveConfirmAndReleaseIndependently() {
    RegistrationSession registration = registration();
    RegistrationAmendment amendment = mock(RegistrationAmendment.class);
    when(amendment.getId()).thenReturn(UUID.randomUUID());
    RegistrationModuleOption option =
        new RegistrationModuleOption(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "CSC401",
            "Distributed Systems",
            "CORE",
            BigDecimal.valueOf(12),
            BigDecimal.valueOf(50),
            1);
    ModuleCapacityProjection projection = projection(option.curriculumModuleId(), 5);
    when(projections.lockForAllocation(
            registration.getAcademicPeriodId(), option.curriculumModuleId()))
        .thenReturn(Optional.of(projection));
    when(allocations.countByProjectionIdAndStatusInAndDeletedAtIsNull(
            org.mockito.ArgumentMatchers.eq(projection.getId()), anyCollection()))
        .thenReturn(0L);

    service.reserveAmendment(registration, amendment, List.of(option), UUID.randomUUID());
    ArgumentCaptor<ModuleCapacityAllocation> captured =
        ArgumentCaptor.forClass(ModuleCapacityAllocation.class);
    verify(allocations).save(captured.capture());
    ModuleCapacityAllocation allocation = captured.getValue();
    when(allocations.findAllByRegistrationAmendmentIdAndDeletedAtIsNull(amendment.getId()))
        .thenReturn(List.of(allocation));

    service.confirmAmendment(amendment);
    assertEquals(ModuleCapacityAllocation.Status.CONFIRMED, allocation.getStatus());
    service.releaseAmendment(amendment, "Module removed from approved amendment.");
    assertEquals(ModuleCapacityAllocation.Status.RELEASED, allocation.getStatus());
  }

  @Test
  void registrationAllocation_shouldConfirmAndReleaseOnlyRelevantOccupiedModules() {
    RegistrationSession registration = registration();
    RegistrationModule kept = module("CSC501");
    RegistrationModule dropped = module("CSC502");
    ModuleCapacityAllocation keptAllocation =
        new ModuleCapacityAllocation(
            projection(kept.getCurriculumModuleId(), 5), registration, kept, NOW);
    ModuleCapacityAllocation droppedAllocation =
        new ModuleCapacityAllocation(
            projection(dropped.getCurriculumModuleId(), 5), registration, dropped, NOW);
    RegistrationAmendment amendment = mock(RegistrationAmendment.class);
    ModuleCapacityAllocation amendmentAllocation =
        new ModuleCapacityAllocation(
            projection(UUID.randomUUID(), 5), registration, amendment, null, NOW);
    when(allocations.findAllByRegistrationSessionIdAndDeletedAtIsNull(registration.getId()))
        .thenReturn(List.of(keptAllocation, droppedAllocation, amendmentAllocation));

    service.confirm(registration);
    assertEquals(ModuleCapacityAllocation.Status.CONFIRMED, keptAllocation.getStatus());
    assertEquals(ModuleCapacityAllocation.Status.CONFIRMED, droppedAllocation.getStatus());
    assertEquals(ModuleCapacityAllocation.Status.RESERVED, amendmentAllocation.getStatus());

    service.releaseDroppedModules(registration, Set.of(), "No-op.");
    service.releaseDroppedModules(
        registration, Set.of(dropped.getCurriculumModuleId()), "Module removed from registration.");
    assertEquals(ModuleCapacityAllocation.Status.CONFIRMED, keptAllocation.getStatus());
    assertEquals(ModuleCapacityAllocation.Status.RELEASED, droppedAllocation.getStatus());
  }

  @Test
  void project_shouldCreateAndUpdateCapacityWithoutAcceptingStaleVersions() {
    UUID periodId = UUID.randomUUID();
    UUID curriculumId = UUID.randomUUID();
    UUID moduleId = UUID.randomUUID();
    when(projections.findByAcademicPeriodIdAndCurriculumModuleIdAndDeletedAtIsNull(
            periodId, curriculumId))
        .thenReturn(Optional.empty());

    ModuleCapacityProjection created =
        service.project(periodId, curriculumId, moduleId, 30, "academic-setup-service", 2);
    assertEquals(30, created.getCapacityLimit());
    assertEquals("academic-setup-service", created.getSourceService());
    assertEquals(NOW, created.getProjectedAt());

    ReflectionTestUtils.setField(created, "id", UUID.randomUUID());
    when(projections.findByAcademicPeriodIdAndCurriculumModuleIdAndDeletedAtIsNull(
            periodId, curriculumId))
        .thenReturn(Optional.of(created));
    ModuleCapacityProjection updated =
        service.project(periodId, curriculumId, moduleId, 35, "academic-setup-service", 3);
    assertEquals(35, updated.getCapacityLimit());
    assertEquals(3, updated.getSourceVersion());

    assertEquals(
        "A stale capacity projection cannot replace a newer version.",
        assertThrows(
                IllegalStateException.class,
                () -> service.project(periodId, curriculumId, moduleId, 20, "stale", 2))
            .getMessage());
  }

  @Test
  void capacityDomain_shouldValidateProjectionAndAllocationTransitions() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ModuleCapacityProjection(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 0, "source", 1, NOW));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new ModuleCapacityProjection(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, " ", 1, NOW));

    ModuleCapacityAllocation allocation =
        new ModuleCapacityAllocation(
            projection(UUID.randomUUID(), 1), registration(), module("CSC601"), NOW);
    allocation.confirm(NOW);
    assertThrows(IllegalStateException.class, () -> allocation.confirm(NOW));
    assertThrows(IllegalArgumentException.class, () -> allocation.release(" ", NOW));
    assertEquals(ModuleCapacityAllocation.Status.CONFIRMED, allocation.getStatus());
    allocation.release("Registration cancelled.", NOW);
    allocation.release("Idempotent retry.", NOW);
    assertEquals(ModuleCapacityAllocation.Status.RELEASED, allocation.getStatus());
  }

  private static ModuleCapacityProjection projection(UUID curriculumId, int limit) {
    ModuleCapacityProjection projection =
        new ModuleCapacityProjection(
            UUID.randomUUID(),
            curriculumId,
            UUID.randomUUID(),
            limit,
            "academic-setup-service",
            1,
            NOW.minusSeconds(60));
    ReflectionTestUtils.setField(projection, "id", UUID.randomUUID());
    return projection;
  }

  private static RegistrationModule module(String code) {
    RegistrationModule module = mock(RegistrationModule.class);
    when(module.getCurriculumModuleId()).thenReturn(UUID.randomUUID());
    when(module.getModuleId()).thenReturn(UUID.randomUUID());
    when(module.getModuleCode()).thenReturn(code);
    return module;
  }

  private static RegistrationSession registration() {
    StudentProfile student = mock(StudentProfile.class);
    StudentProgrammeEnrolment enrolment = mock(StudentProgrammeEnrolment.class);
    RegistrationSession registration = mock(RegistrationSession.class);
    when(student.getId()).thenReturn(UUID.randomUUID());
    when(enrolment.getId()).thenReturn(UUID.randomUUID());
    when(registration.getId()).thenReturn(UUID.randomUUID());
    when(registration.getStudent()).thenReturn(student);
    when(registration.getProgrammeEnrolment()).thenReturn(enrolment);
    when(registration.getAcademicPeriodId()).thenReturn(UUID.randomUUID());
    return registration;
  }
}
