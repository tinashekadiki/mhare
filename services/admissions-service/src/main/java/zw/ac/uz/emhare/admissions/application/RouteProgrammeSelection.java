package zw.ac.uz.emhare.admissions.application;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeProgrammeMapping;
import zw.ac.uz.emhare.admissions.domain.model.ProgrammeScope;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationTypeProgrammeMappingRepository;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;

/**
 * Resolve the saved selectors against current Academic Setup data, never materialising
 * matches. @author Tinashe K
 */
record RouteProgrammeSelection(
    ProgrammeScope scope, List<ApplicationTypeProgrammeMapping> mappings) {
  static RouteProgrammeSelection load(
      ApplicationType type, ApplicationTypeProgrammeMappingRepository repository) {
    return new RouteProgrammeSelection(
        type.programmeScope(),
        repository.findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderByProgrammeCodeAsc(
            type.getId()));
  }

  private Set<UUID> includes() {
    return mappings.stream()
        .map(ApplicationTypeProgrammeMapping::getProgrammeId)
        .collect(Collectors.toSet());
  }

  Set<UUID> eligibleIds(AcademicSetupCatalogueClient academic) {
    var included = includes();
    return scope.hasRules() ? academic.matchingProgrammeIds(scope, included) : included;
  }
}
