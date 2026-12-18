package zw.ac.uz.emhare.academicsetup;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.service.registry.ImportHttpServices;
import zw.ac.uz.emhare.academicsetup.curriculum.infrastructure.client.AssessmentResultsUsageHttpService;
import zw.ac.uz.emhare.academicsetup.curriculum.infrastructure.client.StudentRecordsUsageHttpService;
import zw.ac.uz.emhare.academicsetup.integration.AcademicUnitUsageClient;
import zw.ac.uz.emhare.academicsetup.integration.http.CoreIdentityHttpService;

/**
 * @author Tinashe K
 */
@SpringBootApplication(scanBasePackages = "zw.ac.uz.emhare")
@ImportHttpServices(group = "student-records", types = StudentRecordsUsageHttpService.class)
@ImportHttpServices(group = "assessment-results", types = AssessmentResultsUsageHttpService.class)
@ImportHttpServices(
    group = "admissions",
    types =
        zw.ac.uz.emhare.academicsetup.integration.http.AdmissionsIntakeReadinessHttpService.class)
@ImportHttpServices(group = "core-identity", types = CoreIdentityHttpService.class)
@ImportHttpServices(group = "core-identity", types = AcademicUnitUsageClient.CoreIdentity.class)
@ImportHttpServices(group = "admissions", types = AcademicUnitUsageClient.Admissions.class)
@ImportHttpServices(group = "finance", types = AcademicUnitUsageClient.Finance.class)
@ImportHttpServices(group = "student-records", types = AcademicUnitUsageClient.StudentRecords.class)
public class AcademicSetupServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(AcademicSetupServiceApplication.class, args);
  }
}
