package zw.ac.uz.emhare.admissions.application;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRepository;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;

/**
 * Records the intake academic year on applications created before it was captured at draft
 * creation. The year lives in Academic Setup, so a database migration cannot fill it. Runs from
 * staff requests, whose token can read intakes; once old rows are filled it costs one indexed
 * query.
 *
 * @author Tinashe K
 */
@Component
public class ApplicationIntakeAcademicYearBackfill {
  private static final Logger LOGGER =
      LoggerFactory.getLogger(ApplicationIntakeAcademicYearBackfill.class);

  private final ApplicationRepository applicationRepository;
  private final AcademicSetupCatalogueClient academicSetupCatalogueClient;

  public ApplicationIntakeAcademicYearBackfill(
      ApplicationRepository applicationRepository,
      AcademicSetupCatalogueClient academicSetupCatalogueClient) {
    this.applicationRepository = applicationRepository;
    this.academicSetupCatalogueClient = academicSetupCatalogueClient;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void backfill() {
    List<Application> applications =
        applicationRepository.findTop200ByIntakeAcademicYearIdIsNullAndAdmissionCycleIsNull();
    if (applications.isEmpty()) return;
    Map<UUID, UUID> academicYearByIntake = new LinkedHashMap<>();
    for (Application application : applications) {
      UUID intakeId = application.getIntakeId();
      try {
        UUID academicYearId =
            academicYearByIntake.computeIfAbsent(
                intakeId,
                id -> academicSetupCatalogueClient.getAdmissionsIntake(id).academicYearId());
        application.recordIntakeAcademicYear(academicYearId);
      } catch (RuntimeException exception) {
        LOGGER.warn(
            "Could not resolve the academic year for intake {}; retrying later. ({})",
            intakeId,
            exception.getClass().getSimpleName());
      }
    }
    applicationRepository.saveAll(applications);
  }
}
