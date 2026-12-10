package zw.ac.uz.emhare.academicsetup.catalogueimport;

import java.util.List;

/** The public file contract for the academic catalogue. @author Tinashe K */
public enum CatalogueDataset {
  UNIT_TYPES(
      "unit-types",
      "Hierarchy levels",
      "ACADEMIC_SETUP_UNIT_TYPE_CREATE",
      "code,name,levelOrder,leafAllowed",
      "COLLEGE,College,1,false\nDEPT,Department,2,true"),
  UNITS(
      "units",
      "Academic units",
      "ACADEMIC_SETUP_UNIT_CREATE",
      "code,name,unitTypeCode,parentCode,legacyFacultyCode,legacyDepartmentCode",
      "SCI,College of Science,COLLEGE,,,\nBIO,Department of Biology,DEPT,SCI,,"),
  PROGRAMME_LEVELS(
      "programme-levels",
      "Programme levels",
      "ACADEMIC_SETUP_PROGRAMME_LEVEL_CREATE",
      "code,name,sortOrder",
      "UG,Undergraduate,1"),
  PROGRAMME_TYPES(
      "programme-types",
      "Programme types",
      "ACADEMIC_SETUP_PROGRAMME_TYPE_CREATE",
      "code,name",
      "BSC,Bachelor of Science"),
  MODULES(
      "modules",
      "Modules",
      "ACADEMIC_SETUP_MODULE_CREATE",
      "code,name,ownerCode,description,creditValue,academicLevel,legacyCourseCode",
      "BIO101,Introductory Biology,BIO,Foundations of biology,12,1,"),
  PROGRAMMES(
      "programmes",
      "Programmes",
      "ACADEMIC_SETUP_PROGRAMME_CREATE",
      "code,name,ownerCode,typeCode,levelCode,awardName,minimumDurationPeriods,maximumDurationPeriods,legacyProgrammeCode",
      "BSBIO,Biology,BIO,BSC,UG,Bachelor of Science in Biology,6,8,"),
  VERSIONS(
      "programme-versions",
      "Curriculum versions",
      "ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE",
      "programmeCode,versionCode,effectiveFrom,effectiveTo",
      "BSBIO,2027.1,2027-01-01,"),
  PLACEMENTS(
      "curriculum-modules",
      "Curriculum Modules",
      "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
      "programmeCode,versionCode,moduleCode,periodNumber,moduleType,creditValue,minimumMarkRequired,sortOrder",
      "BSBIO,2027.1,BIO101,1,COMPULSORY,12,50,1");

  public record Template(
      String path, String label, String permission, List<String> columns, String exampleCsv) {}

  public final Template template;

  CatalogueDataset(String path, String label, String permission, String columns, String samples) {
    template =
        new Template(
            path,
            label,
            permission,
            List.of(columns.split(",")),
            columns + "\r\n" + samples.replace("\n", "\r\n") + "\r\n");
  }
}
