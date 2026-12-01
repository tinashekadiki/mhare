package zw.ac.uz.emhare.academicsetup.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.CreateModuleOfferingPolicy;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.CreateModuleRequirement;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.TimetableSlot;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicModule;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicPeriod;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModule;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModuleRequirement;
import zw.ac.uz.emhare.academicsetup.domain.model.ModuleOfferingPolicy;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeVersion;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.AcademicPeriodRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CurriculumModuleRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CurriculumModuleRequirementRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.ModuleOfferingPolicyRepository;

/**
 * @author Tinashe K
 */
class AcademicRegistrationRuleAdministrationServiceTest {
  private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");

  private CurriculumModuleRepository curriculumModules;
  private AcademicPeriodRepository academicPeriods;
  private CurriculumModuleRequirementRepository requirements;
  private ModuleOfferingPolicyRepository offerings;
  private AcademicRegistrationRuleAdministrationService service;

  @BeforeEach
  void setUp() {
    curriculumModules = mock(CurriculumModuleRepository.class);
    academicPeriods = mock(AcademicPeriodRepository.class);
    requirements = mock(CurriculumModuleRequirementRepository.class);
    offerings = mock(ModuleOfferingPolicyRepository.class);
    service =
        new AcademicRegistrationRuleAdministrationService(
            curriculumModules,
            academicPeriods,
            requirements,
            offerings,
            new ObjectMapper(),
            Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void createAndListRequirement_shouldReturnGovernedModuleSnapshots() {
    UUID programmeVersionId = UUID.randomUUID();
    CurriculumModule module = curriculumModule(programmeVersionId, "CSC201");
    CurriculumModule requiredModule = curriculumModule(programmeVersionId, "CSC101");
    when(curriculumModules.findById(module.getId())).thenReturn(Optional.of(module));
    when(curriculumModules.findById(requiredModule.getId()))
        .thenReturn(Optional.of(requiredModule));
    when(requirements.saveAndFlush(any(CurriculumModuleRequirement.class)))
        .thenAnswer(
            invocation -> {
              CurriculumModuleRequirement requirement = invocation.getArgument(0);
              ReflectionTestUtils.setField(requirement, "id", UUID.randomUUID());
              return requirement;
            });

    var created =
        service.createRequirement(
            new CreateModuleRequirement(
                module.getId(),
                requiredModule.getId(),
                CurriculumModuleRequirement.Type.PREREQUISITE,
                BigDecimal.valueOf(50),
                "Requires the introductory programming Module."));
    CurriculumModuleRequirement listedRequirement =
        new CurriculumModuleRequirement(
            module,
            requiredModule,
            CurriculumModuleRequirement.Type.PREREQUISITE,
            BigDecimal.valueOf(50),
            "Requires the introductory programming Module.");
    when(requirements
            .findAllByCurriculumModuleProgrammeVersionIdAndDeletedAtIsNullOrderByCurriculumModuleSortOrderAsc(
                programmeVersionId))
        .thenReturn(List.of(listedRequirement));

    assertEquals("CSC201", created.moduleCode());
    assertEquals("CSC101", created.requiredModuleCode());
    assertEquals(CurriculumModuleRequirement.Status.DRAFT, created.status());
    assertEquals(1, service.requirements(programmeVersionId).size());
  }

  @Test
  void activateRequirement_shouldUseIndependentActorAndCurrentVersion() {
    UUID programmeVersionId = UUID.randomUUID();
    CurriculumModule module = curriculumModule(programmeVersionId, "CSC201");
    CurriculumModule requiredModule = curriculumModule(programmeVersionId, "CSC101");
    CurriculumModuleRequirement requirement =
        new CurriculumModuleRequirement(
            module,
            requiredModule,
            CurriculumModuleRequirement.Type.COREQUISITE,
            null,
            "These Modules must be taken together.");
    UUID creator = UUID.randomUUID();
    UUID approver = UUID.randomUUID();
    UUID requirementId = UUID.randomUUID();
    ReflectionTestUtils.setField(requirement, "id", requirementId);
    ReflectionTestUtils.setField(requirement, "createdByUserId", creator);
    when(requirements.findByIdAndDeletedAtIsNull(requirementId))
        .thenReturn(Optional.of(requirement));
    when(requirements.saveAndFlush(requirement)).thenReturn(requirement);

    var activated = service.activateRequirement(requirementId, 0, approver);

    assertEquals(CurriculumModuleRequirement.Status.ACTIVE, activated.status());
    assertEquals(approver, activated.approvedByUserId());
    assertEquals(NOW, activated.approvedAt());
  }

  @Test
  void createAndListOffering_shouldSerializeSlotsAndReturnPeriodSnapshot() {
    UUID programmeVersionId = UUID.randomUUID();
    CurriculumModule module = curriculumModule(programmeVersionId, "CSC201");
    AcademicPeriod period = mock(AcademicPeriod.class);
    UUID periodId = UUID.randomUUID();
    when(period.getId()).thenReturn(periodId);
    when(curriculumModules.findById(module.getId())).thenReturn(Optional.of(module));
    when(academicPeriods.findById(periodId)).thenReturn(Optional.of(period));
    when(offerings.saveAndFlush(any(ModuleOfferingPolicy.class)))
        .thenAnswer(
            invocation -> {
              ModuleOfferingPolicy offering = invocation.getArgument(0);
              ReflectionTestUtils.setField(offering, "id", UUID.randomUUID());
              return offering;
            });

    var created =
        service.createOffering(
            new CreateModuleOfferingPolicy(
                periodId,
                module.getId(),
                45,
                List.of(new TimetableSlot("MONDAY", "08:00", "10:00")),
                "Approved teaching plan."));
    ModuleOfferingPolicy persisted =
        new ModuleOfferingPolicy(
            period, module, 45, created.timetableSlotsJson(), created.reason());
    when(offerings
            .findAllByAcademicPeriodIdAndCurriculumModuleProgrammeVersionIdAndDeletedAtIsNullOrderByCurriculumModuleSortOrderAsc(
                periodId, programmeVersionId))
        .thenReturn(List.of(persisted));

    assertEquals(periodId, created.academicPeriodId());
    assertEquals(45, created.capacityLimit());
    assertEquals(true, created.timetableSlotsJson().contains("MONDAY"));
    assertEquals(1, service.offerings(periodId, programmeVersionId).size());
  }

  @Test
  void activateOffering_shouldPersistApprovalEvidence() {
    AcademicPeriod period = mock(AcademicPeriod.class);
    when(period.getId()).thenReturn(UUID.randomUUID());
    CurriculumModule module = curriculumModule(UUID.randomUUID(), "CSC201");
    ModuleOfferingPolicy offering =
        new ModuleOfferingPolicy(period, module, null, null, "Approved flexible offering.");
    UUID offeringId = UUID.randomUUID();
    UUID creator = UUID.randomUUID();
    UUID approver = UUID.randomUUID();
    ReflectionTestUtils.setField(offering, "id", offeringId);
    ReflectionTestUtils.setField(offering, "createdByUserId", creator);
    when(offerings.findByIdAndDeletedAtIsNull(offeringId)).thenReturn(Optional.of(offering));
    when(offerings.saveAndFlush(offering)).thenReturn(offering);

    var activated = service.activateOffering(offeringId, 0, approver);

    assertEquals(ModuleOfferingPolicy.Status.ACTIVE, activated.status());
    assertEquals("[]", activated.timetableSlotsJson());
    assertEquals(approver, activated.approvedByUserId());
  }

  @Test
  void missingRecords_shouldFailClosedWithOperatorMessage() {
    UUID unknown = UUID.randomUUID();
    when(curriculumModules.findById(unknown)).thenReturn(Optional.empty());
    when(academicPeriods.findById(unknown)).thenReturn(Optional.empty());
    when(requirements.findByIdAndDeletedAtIsNull(unknown)).thenReturn(Optional.empty());
    when(offerings.findByIdAndDeletedAtIsNull(unknown)).thenReturn(Optional.empty());

    assertEquals(
        "Curriculum Module was not found.",
        assertThrows(
                IllegalArgumentException.class,
                () ->
                    service.createRequirement(
                        new CreateModuleRequirement(
                            unknown,
                            UUID.randomUUID(),
                            CurriculumModuleRequirement.Type.PREREQUISITE,
                            null,
                            "Missing Module.")))
            .getMessage());
    assertEquals(
        "Academic period was not found.",
        assertThrows(
                IllegalArgumentException.class,
                () ->
                    service.createOffering(
                        new CreateModuleOfferingPolicy(
                            unknown, unknown, null, null, "Missing period.")))
            .getMessage());
    assertThrows(
        IllegalArgumentException.class,
        () -> service.activateRequirement(unknown, 0, UUID.randomUUID()));
    assertThrows(
        IllegalArgumentException.class,
        () -> service.activateOffering(unknown, 0, UUID.randomUUID()));
    verify(curriculumModules).findById(unknown);
  }

  private static CurriculumModule curriculumModule(UUID programmeVersionId, String moduleCode) {
    ProgrammeVersion version = mock(ProgrammeVersion.class);
    when(version.getId()).thenReturn(programmeVersionId);
    AcademicModule academicModule = mock(AcademicModule.class);
    when(academicModule.getCode()).thenReturn(moduleCode);
    CurriculumModule module = mock(CurriculumModule.class);
    when(module.getId()).thenReturn(UUID.randomUUID());
    when(module.getProgrammeVersion()).thenReturn(version);
    when(module.getAcademicModule()).thenReturn(academicModule);
    return module;
  }
}
