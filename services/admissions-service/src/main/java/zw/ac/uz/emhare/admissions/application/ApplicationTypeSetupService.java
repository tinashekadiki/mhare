package zw.ac.uz.emhare.admissions.application;

import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.api.model.ConfigureApplicationRouteRequest;
import zw.ac.uz.emhare.admissions.api.model.CreateConfiguredApplicationTypeRequest;

/**
 * Create a type and validate its initial configuration in the same transaction. @author Tinashe K
 */
@Service
public class ApplicationTypeSetupService {
  private final AdmissionsSelectionOfferService types;
  private final ApplicationRouteConfigurationService routes;

  public ApplicationTypeSetupService(
      AdmissionsSelectionOfferService types, ApplicationRouteConfigurationService routes) {
    this.types = types;
    this.routes = routes;
  }

  @Transactional
  public ApplicationRouteConfigurationSummary create(
      CreateConfiguredApplicationTypeRequest request, UUID actor, String authorization) {
    var type = request.type();
    if (request.feeFree() && type.financeFeeStructureId() != null) {
      throw new IllegalArgumentException("Choose a Finance fee or a fee exemption, not both.");
    }
    if (request.changeReason().trim().length() < 10) {
      throw new IllegalArgumentException("Provide at least 10 characters for the change reason.");
    }
    var created =
        types.createApplicationType(
            type.code(),
            type.name(),
            type.requiresEmploymentHistory(),
            type.requiresReferees(),
            type.financeFeeStructureId(),
            type.financeFeeStructureCode(),
            type.financeFeeStructureName(),
            type.active());
    // Use the same sections, reference thresholds and document categories as a saved draft.
    var defaults = routes.configuration(created.id());
    var configuration =
        new ConfigureApplicationRouteRequest(
            request.programmes(),
            defaults.sections().stream()
                .map(
                    section ->
                        new ConfigureApplicationRouteRequest.SectionInput(
                            section.code(),
                            section.name(),
                            section.required(),
                            section.repeatable(),
                            section.minimumRecords(),
                            section.sortOrder()))
                .toList(),
            defaults.documents().stream()
                .map(
                    document ->
                        new ConfigureApplicationRouteRequest.DocumentInput(
                            document.code(),
                            document.name(),
                            document.required(),
                            document.captureSectionCode(),
                            document.applicantCategoryCodes(),
                            document.sortOrder()))
                .toList(),
            request.feeFree(),
            request.feeFree() ? request.changeReason() : null,
            request.activate(),
            request.researchOnly(),
            request.referenceLetterRequired(),
            request.changeReason(),
            created.version(),
            request.programmeScope());
    return routes.configure(created.id(), actor, configuration, authorization);
  }
}
