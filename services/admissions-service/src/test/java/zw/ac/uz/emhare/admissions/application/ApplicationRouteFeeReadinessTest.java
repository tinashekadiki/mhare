package zw.ac.uz.emhare.admissions.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.FinanceCatalogueClient;

/**
 * @author Tinashe K
 */
class ApplicationRouteFeeReadinessTest {
  @Test
  void activationUsesPublishedProgrammeLevelsAndTheLinkedStructuresEffectiveDate() {
    var academic = mock(AcademicSetupCatalogueClient.class);
    var finance = mock(FinanceCatalogueClient.class);
    var service =
        new ApplicationRouteFeeReadiness(ApplicantCategoryFixtures.LOOKUP, academic, finance);
    var price = mock(FinanceCatalogueClient.ApplicationFeeStructureOption.class);
    var feeId = UUID.randomUUID();
    var programmeId = UUID.randomUUID();
    var levelId = UUID.randomUUID();
    var now = Instant.parse("2026-12-07T00:00:00Z");
    var future = now.plusSeconds(86400);
    var programmes =
        List.of(new AcademicSetupCatalogueClient.FeeProgramme(programmeId, levelId, "ACTIVE"));
    when(academic.programmeFeeCatalogue(org.mockito.ArgumentMatchers.anySet()))
        .thenReturn(
            new AcademicSetupCatalogueClient.ProgrammeFeeCatalogue(
                programmes,
                List.of(
                    new AcademicSetupCatalogueClient.FeeProgrammeLevel(levelId, "UG", "ACTIVE"))));
    when(finance.applicationFeeStructureOptions(
            "token", java.util.Map.of("id", feeId.toString(), "size", "1")))
        .thenReturn(new FinanceCatalogueClient.ApplicationFeeStructureOptions(List.of(price), 1));
    when(price.id()).thenReturn(feeId);
    when(price.status()).thenReturn("ACTIVE");
    when(price.effectiveFrom()).thenReturn(future);
    service.requirePricedRoute("UG", feeId, Set.of(programmeId), now, "token");
    for (var category : ApplicantCategoryFixtures.ACTIVE)
      verify(finance)
          .resolveApplicationFeeStructure(
              "token",
              new FinanceCatalogueClient.ResolveApplicationFeeStructureRequest(
                  "APPLICATION", future, levelId, "UG", category.id()));
    assertThrows(
        IllegalStateException.class,
        () -> service.requirePricedRoute("UG", feeId, Set.of(UUID.randomUUID()), now, "token"));
    var postgraduateProgrammeId = UUID.randomUUID();
    var postgraduateLevelId = UUID.randomUUID();
    when(academic.programmeFeeCatalogue(org.mockito.ArgumentMatchers.anySet()))
        .thenReturn(
            new AcademicSetupCatalogueClient.ProgrammeFeeCatalogue(
                List.of(
                    programmes.getFirst(),
                    new AcademicSetupCatalogueClient.FeeProgramme(
                        postgraduateProgrammeId, postgraduateLevelId, "ACTIVE")),
                List.of(
                    new AcademicSetupCatalogueClient.FeeProgrammeLevel(levelId, "UG", "ACTIVE"),
                    new AcademicSetupCatalogueClient.FeeProgrammeLevel(
                        postgraduateLevelId, "PG", "ACTIVE"))));
    var mixedLevels =
        assertThrows(
            IllegalStateException.class,
            () ->
                service.requirePricedRoute(
                    "UG", feeId, Set.of(programmeId, postgraduateProgrammeId), now, "token"));
    assertTrue(mixedLevels.getMessage().contains("one programme level"));
    when(price.effectiveUntil()).thenReturn(now.minusSeconds(1));
    assertThrows(
        IllegalStateException.class,
        () -> service.requirePricedRoute("UG", feeId, Set.of(programmeId), now, "token"));
    when(price.status()).thenReturn("DRAFT");
    assertThrows(
        IllegalStateException.class,
        () -> service.requirePricedRoute("UG", feeId, Set.of(programmeId), now, "token"));
  }

  @Test
  void verifiesEveryMatchingProgrammeLevelAndTheCurrentPricingInterval() {
    var academic = mock(AcademicSetupCatalogueClient.class);
    var finance = mock(FinanceCatalogueClient.class);
    var readiness =
        new ApplicationRouteFeeReadiness(ApplicantCategoryFixtures.LOOKUP, academic, finance);
    var price = mock(FinanceCatalogueClient.ApplicationFeeStructureOption.class);
    var other = mock(FinanceCatalogueClient.ApplicationFeeStructureOption.class);
    UUID feeId = UUID.randomUUID(), levelId = UUID.randomUUID(), programmeId = UUID.randomUUID();
    Instant today = Instant.parse("2027-01-13T00:00:00Z");
    when(price.id()).thenReturn(feeId);
    when(price.status()).thenReturn("ACTIVE");
    when(price.effectiveUntil()).thenReturn(today.plusSeconds(3600));
    when(finance.applicationFeeStructureOptions(
            "token", java.util.Map.of("id", feeId.toString(), "size", "1")))
        .thenReturn(
            new FinanceCatalogueClient.ApplicationFeeStructureOptions(List.of(other, price), 2));
    var eligible = new AcademicSetupCatalogueClient.FeeProgramme(programmeId, levelId, "ACTIVE");
    var unrelated =
        new AcademicSetupCatalogueClient.FeeProgramme(UUID.randomUUID(), levelId, "ACTIVE");
    var inactive = new AcademicSetupCatalogueClient.FeeProgramme(programmeId, levelId, "RETIRED");
    var level = new AcademicSetupCatalogueClient.FeeProgrammeLevel(levelId, "UG", "ACTIVE");
    var foreignLevel =
        new AcademicSetupCatalogueClient.FeeProgrammeLevel(UUID.randomUUID(), "PG", "ACTIVE");
    var archivedLevel =
        new AcademicSetupCatalogueClient.FeeProgrammeLevel(levelId, "UG", "ARCHIVED");
    when(academic.programmeFeeCatalogue(org.mockito.ArgumentMatchers.anySet()))
        .thenReturn(
            new AcademicSetupCatalogueClient.ProgrammeFeeCatalogue(
                List.of(eligible, unrelated, inactive), List.of(level, foreignLevel)));
    for (var effectiveFrom : java.util.Arrays.asList(null, today.minusSeconds(1))) {
      when(price.effectiveFrom()).thenReturn(effectiveFrom);
      readiness.requirePricedRoute("UG", feeId, Set.of(programmeId), today, "token");
    }
    var requiredFee =
        new FinanceCatalogueClient.ResolveApplicationFeeStructureRequest(
            "APPLICATION", today, levelId, "UG", ApplicantCategoryFixtures.ACTIVE.getFirst().id());
    when(finance.resolveApplicationFeeStructure("token", requiredFee))
        .thenThrow(new IllegalStateException("Missing category rate"));
    assertThrows(
        IllegalStateException.class,
        () -> readiness.requirePricedRoute("UG", feeId, Set.of(programmeId), today, "token"));
    when(academic.programmeFeeCatalogue(org.mockito.ArgumentMatchers.anySet()))
        .thenReturn(
            new AcademicSetupCatalogueClient.ProgrammeFeeCatalogue(
                List.of(eligible), List.of(archivedLevel, foreignLevel)));
    assertTrue(
        assertThrows(
                IllegalStateException.class,
                () ->
                    readiness.requirePricedRoute("UG", feeId, Set.of(programmeId), today, "token"))
            .getMessage()
            .contains("active programme level"));
  }
}
