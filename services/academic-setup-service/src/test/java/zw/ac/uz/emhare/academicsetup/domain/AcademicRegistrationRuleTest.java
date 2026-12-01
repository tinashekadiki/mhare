package zw.ac.uz.emhare.academicsetup.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.academicsetup.api.model.AcademicRegistrationRuleModels.TimetableSlot;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModule;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModuleRequirement;
import zw.ac.uz.emhare.academicsetup.domain.model.ModuleOfferingPolicy;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeVersion;

/**
 * @author Tinashe K
 */
class AcademicRegistrationRuleTest {
  @Test
  void requirementActivationEnforcesIndependentApprovalAndOptimisticVersion() {
    ProgrammeVersion version = mock(ProgrammeVersion.class);
    UUID versionId = UUID.randomUUID();
    when(version.getId()).thenReturn(versionId);
    CurriculumModule module = mock(CurriculumModule.class);
    CurriculumModule required = mock(CurriculumModule.class);
    when(module.getId()).thenReturn(UUID.randomUUID());
    when(required.getId()).thenReturn(UUID.randomUUID());
    when(module.getProgrammeVersion()).thenReturn(version);
    when(required.getProgrammeVersion()).thenReturn(version);
    CurriculumModuleRequirement requirement =
        new CurriculumModuleRequirement(
            module,
            required,
            CurriculumModuleRequirement.Type.PREREQUISITE,
            BigDecimal.valueOf(50),
            "Approved by the curriculum committee.");
    UUID creator = UUID.randomUUID();
    ReflectionTestUtils.setField(requirement, "createdByUserId", creator);

    assertThrows(
        IllegalStateException.class,
        () -> requirement.activate(creator, Instant.parse("2026-08-30T10:00:00Z"), 0));
    requirement.activate(UUID.randomUUID(), Instant.parse("2026-08-30T10:00:00Z"), 0);

    assertEquals(CurriculumModuleRequirement.Status.ACTIVE, requirement.getStatus());
  }

  @Test
  void timetableSlotsRejectUnknownDaysAndNonPositiveIntervals() {
    assertThrows(
        IllegalArgumentException.class, () -> new TimetableSlot("FUNDAY", "08:00", "10:00"));
    assertThrows(
        IllegalArgumentException.class, () -> new TimetableSlot("MONDAY", "10:00", "09:00"));
  }

  @Test
  void moduleOfferingPolicyValidatesCapacityReasonAndIndependentActivation() {
    CurriculumModule module = mock(CurriculumModule.class);
    var period = mock(zw.ac.uz.emhare.academicsetup.domain.model.AcademicPeriod.class);
    assertThrows(
        IllegalArgumentException.class,
        () -> new ModuleOfferingPolicy(period, module, 0, "[]", "Invalid capacity."));
    assertThrows(
        IllegalArgumentException.class,
        () -> new ModuleOfferingPolicy(period, module, 10, "[]", " "));

    ModuleOfferingPolicy offering =
        new ModuleOfferingPolicy(period, module, 10, "  [{\"day\":\"MONDAY\"}]  ", " Approved ");
    UUID creator = UUID.randomUUID();
    UUID approver = UUID.randomUUID();
    ReflectionTestUtils.setField(offering, "createdByUserId", creator);

    assertEquals(ModuleOfferingPolicy.Status.DRAFT, offering.getStatus());
    assertEquals("[{\"day\":\"MONDAY\"}]", offering.getTimetableSlotsJson());
    assertEquals("Approved", offering.getReason());
    assertThrows(
        IllegalStateException.class,
        () -> offering.activate(approver, Instant.parse("2026-08-30T10:00:00Z"), 1));
    assertThrows(
        IllegalStateException.class,
        () -> offering.activate(creator, Instant.parse("2026-08-30T10:00:00Z"), 0));

    Instant approvedAt = Instant.parse("2026-08-30T10:00:00Z");
    offering.activate(approver, approvedAt, 0);

    assertEquals(ModuleOfferingPolicy.Status.ACTIVE, offering.getStatus());
    assertEquals(approver, offering.getApprovedByUserId());
    assertEquals(approvedAt, offering.getApprovedAt());
    assertThrows(
        IllegalStateException.class,
        () -> offering.activate(UUID.randomUUID(), approvedAt.plusSeconds(1), 0));
  }

  @Test
  void moduleRequirementsRejectInvalidReferencesMarksReasonsAndApprovals() {
    ProgrammeVersion version = mock(ProgrammeVersion.class);
    ProgrammeVersion otherVersion = mock(ProgrammeVersion.class);
    UUID versionId = UUID.randomUUID();
    UUID otherVersionId = UUID.randomUUID();
    when(version.getId()).thenReturn(versionId);
    when(otherVersion.getId()).thenReturn(otherVersionId);
    CurriculumModule module = module(version, UUID.randomUUID());
    CurriculumModule required = module(version, UUID.randomUUID());
    CurriculumModule otherProgrammeRequired = module(otherVersion, UUID.randomUUID());

    assertThrows(
        IllegalArgumentException.class,
        () ->
            new CurriculumModuleRequirement(
                null, required, CurriculumModuleRequirement.Type.PREREQUISITE, null, "Reason"));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new CurriculumModuleRequirement(
                module, null, CurriculumModuleRequirement.Type.PREREQUISITE, null, "Reason"));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new CurriculumModuleRequirement(
                module, module, CurriculumModuleRequirement.Type.PREREQUISITE, null, "Reason"));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new CurriculumModuleRequirement(
                module,
                otherProgrammeRequired,
                CurriculumModuleRequirement.Type.PREREQUISITE,
                null,
                "Reason"));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new CurriculumModuleRequirement(
                module,
                required,
                CurriculumModuleRequirement.Type.PREREQUISITE,
                BigDecimal.valueOf(-1),
                "Reason"));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new CurriculumModuleRequirement(
                module,
                required,
                CurriculumModuleRequirement.Type.PREREQUISITE,
                BigDecimal.valueOf(101),
                "Reason"));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new CurriculumModuleRequirement(
                module, required, CurriculumModuleRequirement.Type.PREREQUISITE, null, null));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new CurriculumModuleRequirement(
                module, required, CurriculumModuleRequirement.Type.PREREQUISITE, null, " "));

    CurriculumModuleRequirement requirement =
        new CurriculumModuleRequirement(
            module,
            required,
            CurriculumModuleRequirement.Type.COREQUISITE,
            null,
            "  Approved rule  ");
    UUID creator = UUID.randomUUID();
    ReflectionTestUtils.setField(requirement, "createdByUserId", creator);
    assertEquals("Approved rule", requirement.getReason());
    assertThrows(
        IllegalStateException.class,
        () -> requirement.activate(UUID.randomUUID(), Instant.now(), 1));
    assertThrows(IllegalStateException.class, () -> requirement.activate(null, Instant.now(), 0));
    assertThrows(
        NullPointerException.class, () -> requirement.activate(UUID.randomUUID(), null, 0));
  }

  @Test
  void offeringPoliciesCoverNullableFieldsAndNullApprover() {
    CurriculumModule module = mock(CurriculumModule.class);
    var period = mock(zw.ac.uz.emhare.academicsetup.domain.model.AcademicPeriod.class);

    assertEquals(
        "[]",
        new ModuleOfferingPolicy(period, module, null, null, "Reason").getTimetableSlotsJson());
    assertEquals(
        "[]",
        new ModuleOfferingPolicy(period, module, null, " ", "Reason").getTimetableSlotsJson());
    assertThrows(
        IllegalArgumentException.class,
        () -> new ModuleOfferingPolicy(period, module, null, "[]", null));

    ModuleOfferingPolicy policy = new ModuleOfferingPolicy(period, module, null, "[]", "Reason");
    assertThrows(IllegalStateException.class, () -> policy.activate(null, Instant.now(), 0));
  }

  private CurriculumModule module(ProgrammeVersion version, UUID id) {
    CurriculumModule module = mock(CurriculumModule.class);
    when(module.getId()).thenReturn(id);
    when(module.getProgrammeVersion()).thenReturn(version);
    return module;
  }
}
