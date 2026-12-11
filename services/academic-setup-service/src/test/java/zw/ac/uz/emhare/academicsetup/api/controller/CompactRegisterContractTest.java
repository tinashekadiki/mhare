package zw.ac.uz.emhare.academicsetup.api.controller;

import static org.mockito.Mockito.mock;

import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicPeriod;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicPeriodType;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnit;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnitType;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicYear;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModule;
import zw.ac.uz.emhare.academicsetup.domain.model.CurriculumModuleRequirement;
import zw.ac.uz.emhare.academicsetup.domain.model.Intake;
import zw.ac.uz.emhare.academicsetup.domain.model.ModuleOfferingPolicy;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeLevel;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeType;
import zw.ac.uz.emhare.academicsetup.domain.model.ProgrammeVersion;
import zw.ac.uz.emhare.testsupport.registers.CompactRegisterContract;

/**
 * @author Tinashe K
 */
class CompactRegisterContractTest {
  @Test
  void routesKnownRegisterRecordsToTheirServiceProjection() throws Exception {
    EntityManager manager = mock(EntityManager.class);
    CompactRegisterContract.verify(
        new CompactRegisterController(manager),
        manager,
        "/api/academic/compact-records",
        Map.ofEntries(
            Map.entry("academic-units", AcademicUnit.class),
            Map.entry("academic-unit-types", AcademicUnitType.class),
            Map.entry("academic-years", AcademicYear.class),
            Map.entry("academic-period-types", AcademicPeriodType.class),
            Map.entry("academic-periods", AcademicPeriod.class),
            Map.entry("intakes", Intake.class),
            Map.entry("programme-levels", ProgrammeLevel.class),
            Map.entry("programme-types", ProgrammeType.class),
            Map.entry("programme-versions", ProgrammeVersion.class),
            Map.entry("curriculum-modules", CurriculumModule.class),
            Map.entry("module-requirements", CurriculumModuleRequirement.class),
            Map.entry("module-offering-policies", ModuleOfferingPolicy.class)));
  }
}
