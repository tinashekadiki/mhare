package zw.ac.uz.emhare.finance.catalogue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.common.web.ApplicantCategoryLookup;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.AcademicUnitPathItem;
import zw.ac.uz.emhare.finance.catalogue.api.model.FinanceFeeStructureApiModels.ResolveStructure;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceFeeCatalogue;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceFeeRule;
import zw.ac.uz.emhare.finance.catalogue.domain.model.FinanceFeeStructure;
import zw.ac.uz.emhare.finance.catalogue.infrastructure.persistence.FinanceFeeCatalogueRepository;
import zw.ac.uz.emhare.finance.catalogue.infrastructure.persistence.FinanceFeeRuleRepository;
import zw.ac.uz.emhare.finance.catalogue.infrastructure.persistence.FinanceFeeRuleScopeRepository;
import zw.ac.uz.emhare.finance.catalogue.infrastructure.persistence.FinanceFeeStructureAttachmentRepository;
import zw.ac.uz.emhare.finance.catalogue.infrastructure.persistence.FinanceFeeStructureRepository;
import zw.ac.uz.emhare.finance.payment.domain.model.ExchangeRate;
import zw.ac.uz.emhare.finance.payment.infrastructure.persistence.ExchangeRateRepository;

/**
 * @author Tinashe K
 */
class FinanceFeeStructureTest {
  private static final Instant EFFECTIVE_AT = Instant.parse("2027-02-01T00:00:00Z");
  private static final UUID UG_LEVEL_ID = UUID.randomUUID();
  private static final String UG_LEVEL_CODE = "UG";

  @Test
  void requiresAcademicApplicationAndAccommodationScopesToFollowTheirOwnRules() {
    UUID actor = UUID.randomUUID();
    UUID periodId = UUID.randomUUID();
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new FinanceFeeStructure(
                "SCI-PERIOD",
                "Science period fees",
                null,
                FinanceFeeStructure.FeeContext.ACADEMIC,
                FinanceFeeStructure.ScopeType.ACADEMIC_UNIT,
                UUID.randomUUID(),
                "SCI",
                "Faculty of Science",
                UG_LEVEL_ID,
                UG_LEVEL_CODE,
                "Undergraduate",
                periodId,
                "2027-S1",
                "2027 Semester 1",
                1,
                null,
                "USD",
                EFFECTIVE_AT,
                null,
                actor));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new FinanceFeeStructure(
                "APP-WRONG",
                "Application",
                null,
                FinanceFeeStructure.FeeContext.APPLICATION,
                FinanceFeeStructure.ScopeType.PROGRAMME_TYPE,
                UUID.randomUUID(),
                "DEGREE",
                "Degree",
                UG_LEVEL_ID,
                UG_LEVEL_CODE,
                "Undergraduate",
                null,
                null,
                null,
                null,
                null,
                "USD",
                EFFECTIVE_AT,
                null,
                actor));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new FinanceFeeStructure(
                "ACCOM-WRONG",
                "Accommodation",
                null,
                FinanceFeeStructure.FeeContext.ACCOMMODATION,
                FinanceFeeStructure.ScopeType.ACADEMIC_UNIT,
                UUID.randomUUID(),
                "SCI",
                "Faculty of Science",
                UG_LEVEL_ID,
                UG_LEVEL_CODE,
                "Undergraduate",
                null,
                null,
                null,
                null,
                null,
                "USD",
                EFFECTIVE_AT,
                null,
                actor));
    FinanceFeeStructure academic =
        new FinanceFeeStructure(
            "SCI-FEES",
            "Science fees",
            null,
            FinanceFeeStructure.FeeContext.ACADEMIC,
            FinanceFeeStructure.ScopeType.ACADEMIC_UNIT,
            UUID.randomUUID(),
            "SCI",
            "Faculty of Science",
            UG_LEVEL_ID,
            UG_LEVEL_CODE,
            "Undergraduate",
            null,
            null,
            null,
            null,
            null,
            "USD",
            EFFECTIVE_AT,
            null,
            actor);
    assertEquals(FinanceFeeStructure.Status.DRAFT, academic.getStatus());
    FinanceFeeStructure application =
        new FinanceFeeStructure(
            "APP-UG-LOCAL",
            "Local undergraduate application",
            null,
            FinanceFeeStructure.FeeContext.APPLICATION,
            FinanceFeeStructure.ScopeType.PROGRAMME_LEVEL,
            UG_LEVEL_ID,
            UG_LEVEL_CODE,
            "Undergraduate",
            UG_LEVEL_ID,
            UG_LEVEL_CODE,
            "Undergraduate",
            null,
            null,
            null,
            null,
            "LOCAL",
            "USD",
            EFFECTIVE_AT,
            null,
            actor);
    assertEquals("LOCAL", application.getApplicantCategoryCode());
    var mature =
        new FinanceFeeStructure(
            "APP-UG-MATURE",
            "Mature Entry",
            null,
            FinanceFeeStructure.FeeContext.APPLICATION,
            FinanceFeeStructure.ScopeType.PROGRAMME_LEVEL,
            UG_LEVEL_ID,
            UG_LEVEL_CODE,
            "Undergraduate",
            UG_LEVEL_ID,
            UG_LEVEL_CODE,
            "Undergraduate",
            null,
            null,
            null,
            null,
            "MATURE_ENTRY",
            "USD",
            EFFECTIVE_AT,
            null,
            actor);
    assertEquals("MATURE_ENTRY", mature.getApplicantCategoryCode());
  }

  @Test
  void programmeStructureReplacesLowerAndHigherAcademicUnitStructuresAsAWhole() {
    UUID periodId = UUID.randomUUID();
    UUID programmeId = UUID.randomUUID();
    UUID departmentId = UUID.randomUUID();
    UUID facultyId = UUID.randomUUID();
    FinanceFeeStructure institution =
        activeStructure("INST", FinanceFeeStructure.ScopeType.INSTITUTION, null, periodId, null);
    FinanceFeeStructure faculty =
        activeStructure(
            "FAC", FinanceFeeStructure.ScopeType.ACADEMIC_UNIT, facultyId, periodId, null);
    FinanceFeeStructure department =
        activeStructure(
            "DEPT", FinanceFeeStructure.ScopeType.ACADEMIC_UNIT, departmentId, periodId, null);
    FinanceFeeStructure programme =
        activeStructure(
            "PROG", FinanceFeeStructure.ScopeType.PROGRAMME, programmeId, periodId, null);
    GovernedFinanceFeeStructureService service =
        serviceWith(institution, faculty, department, programme);

    var resolved =
        service.resolve(
            new ResolveStructure(
                FinanceFeeStructure.FeeContext.ACADEMIC,
                EFFECTIVE_AT,
                periodId,
                programmeId,
                List.of(
                    new AcademicUnitPathItem(departmentId, "ACC", "Accounting"),
                    new AcademicUnitPathItem(facultyId, "COM", "Commerce")),
                UG_LEVEL_ID,
                UG_LEVEL_CODE,
                null,
                null,
                1));

    assertEquals("PROG", resolved.code());
  }

  @Test
  void nearestAcademicUnitReplacesItsParentWhenNoProgrammeOverrideExists() {
    UUID periodId = UUID.randomUUID();
    UUID departmentId = UUID.randomUUID();
    UUID facultyId = UUID.randomUUID();
    FinanceFeeStructure faculty =
        activeStructure(
            "FAC", FinanceFeeStructure.ScopeType.ACADEMIC_UNIT, facultyId, periodId, null);
    FinanceFeeStructure department =
        activeStructure(
            "DEPT", FinanceFeeStructure.ScopeType.ACADEMIC_UNIT, departmentId, periodId, null);
    GovernedFinanceFeeStructureService service = serviceWith(faculty, department);

    var resolved =
        service.resolve(
            new ResolveStructure(
                FinanceFeeStructure.FeeContext.ACADEMIC,
                EFFECTIVE_AT,
                periodId,
                UUID.randomUUID(),
                List.of(
                    new AcademicUnitPathItem(departmentId, "ACC", "Accounting"),
                    new AcademicUnitPathItem(facultyId, "COM", "Commerce")),
                UG_LEVEL_ID,
                UG_LEVEL_CODE,
                null,
                null,
                1));

    assertEquals("DEPT", resolved.code());
  }

  @Test
  void applicantCategoryOverrideWinsWithinTheMatchingProgrammeLevel() {
    UUID programmeLevelId = UUID.randomUUID();
    FinanceFeeStructure allApplicants =
        activeApplicationStructure("APP-UG-ALL", programmeLevelId, null);
    FinanceFeeStructure localApplicants =
        activeApplicationStructure("APP-UG-LOCAL", programmeLevelId, "LOCAL");
    GovernedFinanceFeeStructureService service = serviceWith(allApplicants, localApplicants);

    var local =
        service.resolve(
            new ResolveStructure(
                FinanceFeeStructure.FeeContext.APPLICATION,
                EFFECTIVE_AT,
                null,
                null,
                List.of(),
                programmeLevelId,
                UG_LEVEL_CODE,
                null,
                "LOCAL",
                null));
    var sadc =
        service.resolve(
            new ResolveStructure(
                FinanceFeeStructure.FeeContext.APPLICATION,
                EFFECTIVE_AT,
                null,
                null,
                List.of(),
                programmeLevelId,
                UG_LEVEL_CODE,
                null,
                "SADC",
                null));

    assertEquals("APP-UG-LOCAL", local.code());
    assertEquals("APP-UG-ALL", sadc.code());
  }

  @Test
  void institutionDefaultsDoNotCrossProgrammeLevels() {
    UUID postgraduateLevelId = UUID.randomUUID();
    FinanceFeeStructure undergraduate =
        activeStructure("UG-DEFAULT", FinanceFeeStructure.ScopeType.INSTITUTION, null, null, null);
    FinanceFeeStructure postgraduate =
        activeStructure("PG-DEFAULT", FinanceFeeStructure.ScopeType.INSTITUTION, null, null, null);
    when(postgraduate.getProgrammeLevelId()).thenReturn(postgraduateLevelId);
    when(postgraduate.getProgrammeLevelCode()).thenReturn("PG");
    GovernedFinanceFeeStructureService service = serviceWith(undergraduate, postgraduate);

    var resolved =
        service.resolve(
            new ResolveStructure(
                FinanceFeeStructure.FeeContext.ACADEMIC,
                EFFECTIVE_AT,
                null,
                UUID.randomUUID(),
                List.of(),
                postgraduateLevelId,
                "PG",
                null,
                null,
                1));

    assertEquals("PG-DEFAULT", resolved.code());
  }

  @Test
  void resolvedStructureExposesFinanceOwnedCurrencyAndRateEvidence() {
    UUID structureId = UUID.randomUUID();
    UUID rateId = UUID.randomUUID();
    FinanceFeeStructure structure =
        activeStructure("UG-RATED", FinanceFeeStructure.ScopeType.INSTITUTION, null, null, null);
    when(structure.getId()).thenReturn(structureId);
    FinanceFeeRule rule = mock(FinanceFeeRule.class);
    FinanceFeeCatalogue catalogue = mock(FinanceFeeCatalogue.class);
    ExchangeRate rate = mock(ExchangeRate.class);
    when(rule.getFeeCatalogue()).thenReturn(catalogue);
    when(rule.getStructureLineNumber()).thenReturn(1);
    when(rule.getTransactionAmount()).thenReturn(new java.math.BigDecimal("2500.00"));
    when(rule.getTransactionCurrencyCode()).thenReturn("ZWG");
    when(rule.getBaseCurrencyCode()).thenReturn("USD");
    when(rule.getExchangeRate()).thenReturn(rate);
    when(rate.getId()).thenReturn(rateId);
    when(rate.getRateToBase()).thenReturn(new java.math.BigDecimal("0.04"));
    when(rule.getBaseAmount()).thenReturn(new java.math.BigDecimal("100.00"));
    when(rule.getRatingStatus()).thenReturn(FinanceFeeRule.RatingStatus.RATED);
    when(rule.getStatus()).thenReturn(FinanceFeeRule.Status.APPROVED);
    when(catalogue.getCode()).thenReturn("TUIT");
    when(catalogue.getName()).thenReturn("Tuition");
    FinanceFeeRule unratedRule = mock(FinanceFeeRule.class);
    when(unratedRule.getFeeCatalogue()).thenReturn(catalogue);
    when(unratedRule.getStructureLineNumber()).thenReturn(2);
    when(unratedRule.getTransactionAmount()).thenReturn(new java.math.BigDecimal("500.00"));
    when(unratedRule.getTransactionCurrencyCode()).thenReturn("ZWG");
    when(unratedRule.getBaseCurrencyCode()).thenReturn("USD");
    when(unratedRule.getExchangeRate()).thenReturn(null);
    when(unratedRule.getRatingStatus()).thenReturn(FinanceFeeRule.RatingStatus.UNRATED);
    when(unratedRule.getStatus()).thenReturn(FinanceFeeRule.Status.PENDING_RATE);
    FinanceFeeStructureRepository structures = mock(FinanceFeeStructureRepository.class);
    FinanceFeeRuleRepository rules = mock(FinanceFeeRuleRepository.class);
    when(structures.findAllByStatusAndDeletedAtIsNull(FinanceFeeStructure.Status.ACTIVE))
        .thenReturn(List.of(structure));
    when(rules.findAllByFeeStructureIdAndDeletedAtIsNullOrderByStructureLineNumberAsc(structureId))
        .thenReturn(List.of(rule, unratedRule));
    GovernedFinanceFeeStructureService service =
        new GovernedFinanceFeeStructureService(
            mock(ApplicantCategoryLookup.class),
            structures,
            mock(FinanceFeeCatalogueRepository.class),
            rules,
            mock(FinanceFeeRuleScopeRepository.class),
            mock(FinanceFeeStructureAttachmentRepository.class),
            mock(ExchangeRateRepository.class),
            Clock.fixed(EFFECTIVE_AT, ZoneOffset.UTC));

    var resolved =
        service.resolve(
            new ResolveStructure(
                FinanceFeeStructure.FeeContext.ACADEMIC,
                EFFECTIVE_AT,
                null,
                UUID.randomUUID(),
                List.of(),
                UG_LEVEL_ID,
                UG_LEVEL_CODE,
                null,
                null,
                1));

    assertEquals("USD", resolved.lines().getFirst().baseCurrencyCode());
    assertEquals(rateId, resolved.lines().getFirst().exchangeRateId());
    assertEquals(
        new java.math.BigDecimal("0.04"), resolved.lines().getFirst().exchangeRateToBase());
    assertEquals(null, resolved.lines().get(1).exchangeRateId());
  }

  private GovernedFinanceFeeStructureService serviceWith(FinanceFeeStructure... structures) {
    FinanceFeeStructureRepository structureRepository = mock(FinanceFeeStructureRepository.class);
    FinanceFeeCatalogueRepository catalogueRepository = mock(FinanceFeeCatalogueRepository.class);
    FinanceFeeRuleRepository ruleRepository = mock(FinanceFeeRuleRepository.class);
    FinanceFeeRuleScopeRepository scopeRepository = mock(FinanceFeeRuleScopeRepository.class);
    FinanceFeeStructureAttachmentRepository attachmentRepository =
        mock(FinanceFeeStructureAttachmentRepository.class);
    ExchangeRateRepository exchangeRateRepository = mock(ExchangeRateRepository.class);
    when(structureRepository.findAllByStatusAndDeletedAtIsNull(FinanceFeeStructure.Status.ACTIVE))
        .thenReturn(List.of(structures));
    when(ruleRepository.findAllByFeeStructureIdAndDeletedAtIsNullOrderByStructureLineNumberAsc(
            null))
        .thenReturn(List.of());
    return new GovernedFinanceFeeStructureService(
        mock(ApplicantCategoryLookup.class),
        structureRepository,
        catalogueRepository,
        ruleRepository,
        scopeRepository,
        attachmentRepository,
        exchangeRateRepository,
        Clock.fixed(EFFECTIVE_AT, ZoneOffset.UTC));
  }

  private FinanceFeeStructure activeStructure(
      String code,
      FinanceFeeStructure.ScopeType scopeType,
      UUID referenceId,
      UUID academicPeriodId,
      Integer programmePeriodNumber) {
    FinanceFeeStructure structure = mock(FinanceFeeStructure.class);
    when(structure.getCode()).thenReturn(code);
    when(structure.getName()).thenReturn(code);
    when(structure.getFeeContext()).thenReturn(FinanceFeeStructure.FeeContext.ACADEMIC);
    when(structure.getScopeType()).thenReturn(scopeType);
    when(structure.getScopeReferenceId()).thenReturn(referenceId);
    when(structure.getProgrammeLevelId()).thenReturn(UG_LEVEL_ID);
    when(structure.getProgrammeLevelCode()).thenReturn(UG_LEVEL_CODE);
    when(structure.getProgrammeLevelName()).thenReturn("Undergraduate");
    when(structure.getAcademicPeriodId()).thenReturn(academicPeriodId);
    when(structure.getProgrammePeriodNumber()).thenReturn(programmePeriodNumber);
    when(structure.getTransactionCurrencyCode()).thenReturn("USD");
    when(structure.getEffectiveFrom()).thenReturn(EFFECTIVE_AT.minusSeconds(86400));
    when(structure.getStatus()).thenReturn(FinanceFeeStructure.Status.ACTIVE);
    when(structure.getVersion()).thenReturn(1L);
    return structure;
  }

  private FinanceFeeStructure activeApplicationStructure(
      String code, UUID programmeLevelId, String applicantCategoryCode) {
    FinanceFeeStructure structure = mock(FinanceFeeStructure.class);
    when(structure.getCode()).thenReturn(code);
    when(structure.getName()).thenReturn(code);
    when(structure.getFeeContext()).thenReturn(FinanceFeeStructure.FeeContext.APPLICATION);
    when(structure.getScopeType()).thenReturn(FinanceFeeStructure.ScopeType.PROGRAMME_LEVEL);
    when(structure.getScopeReferenceId()).thenReturn(programmeLevelId);
    when(structure.getProgrammeLevelId()).thenReturn(programmeLevelId);
    when(structure.getProgrammeLevelCode()).thenReturn(UG_LEVEL_CODE);
    when(structure.getProgrammeLevelName()).thenReturn("Undergraduate");
    when(structure.getApplicantCategoryCode()).thenReturn(applicantCategoryCode);
    when(structure.getTransactionCurrencyCode()).thenReturn("USD");
    when(structure.getEffectiveFrom()).thenReturn(EFFECTIVE_AT.minusSeconds(86400));
    when(structure.getStatus()).thenReturn(FinanceFeeStructure.Status.ACTIVE);
    when(structure.getVersion()).thenReturn(1L);
    return structure;
  }
}
