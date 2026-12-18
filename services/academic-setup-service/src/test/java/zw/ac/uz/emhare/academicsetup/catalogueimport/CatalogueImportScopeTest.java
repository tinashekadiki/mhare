package zw.ac.uz.emhare.academicsetup.catalogueimport;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportService.Mode.*;

import jakarta.validation.Validation;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import zw.ac.uz.emhare.academicsetup.application.AcademicSetupService;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnit;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnitType;
import zw.ac.uz.emhare.academicsetup.domain.model.Programme;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CatalogueCodeLookup;

/**
 * @author Tinashe K
 */
class CatalogueImportScopeTest {
  private final UUID matchingScope = UUID.randomUUID();
  private final UUID wrongScope = UUID.randomUUID();
  private final AcademicSetupService setup = mock(AcademicSetupService.class);
  private final CatalogueCodeLookup lookup = mock(CatalogueCodeLookup.class);
  private final PlatformTransactionManager transactionManager =
      mock(PlatformTransactionManager.class);

  static Stream<Arguments> contextualFiles() {
    return Stream.of(
        Arguments.of(
            CatalogueDataset.UNITS, "CHO,Department of Chemistry,DEPT,SCI,,", "parentCode"),
        Arguments.of(CatalogueDataset.MODULES, "BIO101,Biology,BIO,Foundations,12,1,", "ownerCode"),
        Arguments.of(
            CatalogueDataset.PROGRAMMES, "BSBIO,Biology,BIO,BSC,UG,Biology,6,8,", "ownerCode"),
        Arguments.of(CatalogueDataset.VERSIONS, "BSBIO,2027.1,2027-01-01,", "programmeCode"),
        Arguments.of(
            CatalogueDataset.PLACEMENTS,
            "BSBIO,2027.1,BIO101,1,COMPULSORY,12,50,1",
            "programmeCode and versionCode"));
  }

  @ParameterizedTest
  @MethodSource("contextualFiles")
  void rejectsRowsThatResolveToAnEntityOutsideTheSelectedScope(
      CatalogueDataset dataset, String row, String scopeColumn) {
    when(lookup.byCode(AcademicUnitType.class, "DEPT")).thenReturn(UUID.randomUUID());
    when(lookup.byCode(AcademicUnit.class, "SCI")).thenReturn(matchingScope);
    when(lookup.findId(any(), any())).thenReturn(java.util.Optional.of(matchingScope));
    when(lookup.byCode(AcademicUnit.class, "BIO")).thenReturn(matchingScope);
    when(lookup.byCode(Programme.class, "BSBIO")).thenReturn(matchingScope);
    when(lookup.draftVersion("BSBIO", "2027.1")).thenReturn(matchingScope);
    when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

    try (var validatorFactory = Validation.buildDefaultValidatorFactory()) {
      var writer = new CatalogueRowWriter(setup, lookup, validatorFactory.getValidator());
      var importer = new CatalogueImportService(transactionManager, writer);
      assertThatThrownBy(
              () ->
                  importer.process(
                      dataset, "scope.csv", bytes(dataset, row), PREVIEW, "", wrongScope))
          .hasMessageContaining("Row 2")
          .hasMessageContaining(scopeColumn);
      verifyNoInteractions(setup);
    }
  }

  @Test
  void previewDigestIsOnlyUsableWithTheSameScope() {
    var dataset = CatalogueDataset.MODULES;
    byte[] file = bytes(dataset, "BIO101,Biology,BIO,Foundations,12,1,");
    when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

    var writer = mock(CatalogueRowWriter.class);
    var importer = new CatalogueImportService(transactionManager, writer);
    var preview = importer.process(dataset, "scope.csv", file, PREVIEW, "", matchingScope);
    assertThatThrownBy(
            () -> importer.process(dataset, "scope.csv", file, APPLY, preview.digest(), wrongScope))
        .hasMessageContaining("Preview");
    assertThatThrownBy(() -> importer.process(dataset, "scope.csv", file, APPLY, preview.digest()))
        .hasMessageContaining("Preview");
    importer.process(dataset, "scope.csv", file, APPLY, preview.digest(), matchingScope);
    verify(writer, times(2)).create(eq(dataset), any(), eq(matchingScope));
  }

  @Test
  void rootUnitImportsRejectRowsWithParentsAndBindThePreviewToRootScope() {
    when(transactionManager.getTransaction(any()))
        .thenAnswer(call -> new SimpleTransactionStatus());
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      var writer = new CatalogueRowWriter(setup, lookup, factory.getValidator());
      var importer = new CatalogueImportService(transactionManager, writer);
      var dataset = CatalogueDataset.UNITS;
      assertThatThrownBy(
              () ->
                  importer.process(
                      dataset,
                      "units.csv",
                      bytes(dataset, "CHO,Chemistry,DEPT,SCI,,"),
                      PREVIEW,
                      "",
                      null,
                      true))
          .hasMessageContaining("Row 2")
          .hasMessageContaining("parentCode must be blank");
      verifyNoInteractions(setup);

      when(lookup.byCode(AcademicUnitType.class, "FACULTY")).thenReturn(UUID.randomUUID());
      byte[] rootFile = bytes(dataset, "SCI,Science,FACULTY,,,");
      var preview = importer.process(dataset, "units.csv", rootFile, PREVIEW, "", null, true);
      assertThatThrownBy(
              () -> importer.process(dataset, "units.csv", rootFile, APPLY, preview.digest()))
          .hasMessageContaining("Preview");
      importer.process(dataset, "units.csv", rootFile, APPLY, preview.digest(), null, true);
      verify(setup, times(2)).createAcademicUnit(any());
    }
  }

  @Test
  void resolvesParentsBeforeChildrenRegardlessOfFileOrderAndRejectsCycles() {
    when(transactionManager.getTransaction(any()))
        .thenAnswer(call -> new SimpleTransactionStatus());
    var writer = mock(CatalogueRowWriter.class);
    var importer = new CatalogueImportService(transactionManager, writer);
    var dataset = CatalogueDataset.UNITS;
    importer.process(
        dataset,
        "units.csv",
        bytes(dataset, "BIO,Biology,DEPT,sci,,\nSCI,Science,FACULTY,,,"),
        PREVIEW,
        "");
    var order = inOrder(writer);
    order.verify(writer).createHierarchyUnit(argThat(row -> row.number() == 3));
    order.verify(writer).createHierarchyUnit(argThat(row -> row.number() == 2));
    var duplicates =
        importer.process(
            dataset,
            "units.csv",
            bytes(dataset, "BIO,Biology,DEPT,SCI,,\nbio,Duplicate,DEPT,SCI,,"),
            PREVIEW,
            "");
    assertThat(duplicates.errors())
        .singleElement()
        .satisfies(
            error -> {
              assertThat(error.row()).isEqualTo(3);
              assertThat(error.message()).contains("duplicate");
            });
    var cycle =
        importer.process(
            dataset,
            "units.csv",
            bytes(dataset, "BIO,Biology,DEPT,SCI,,\nSCI,Science,FACULTY,BIO,,"),
            PREVIEW,
            "");
    assertThat(cycle.errors()).extracting("row").containsExactly(2, 3);
    assertThat(cycle.errors()).allMatch(error -> error.message().contains("cycle"));
  }

  @Test
  void refusesToApplyAnUnexpectedSelectionOrAChangedParent() {
    when(transactionManager.getTransaction(any()))
        .thenAnswer(call -> new SimpleTransactionStatus());
    var writer = mock(CatalogueRowWriter.class);
    var importer = new CatalogueImportService(transactionManager, writer);
    var dataset = CatalogueDataset.UNITS;
    var file = bytes(dataset, "SCI,Science,FACULTY,,,\nBIO,Biology,DEPT,SCI,,");
    var preview = importer.process(dataset, "units.csv", file, PREVIEW, "", null, false, true);
    when(writer.existingCodes(eq(dataset), any())).thenReturn(java.util.Set.of("SCI"));
    assertThatThrownBy(
            () ->
                importer.process(
                    dataset, "units.csv", file, APPLY, preview.digest(), null, false, true))
        .hasMessageContaining("Preview");
    var selected = importer.process(dataset, "units.csv", file, PREVIEW, "", null, false, true);
    doThrow(new IllegalArgumentException("Parent changed")).when(writer).createHierarchyUnit(any());
    assertThatThrownBy(
            () ->
                importer.process(
                    dataset, "units.csv", file, APPLY, selected.digest(), null, false, true))
        .hasMessageContaining("No records");
    doThrow(new org.springframework.dao.DataIntegrityViolationException("conflict"))
        .when(writer)
        .createHierarchyUnit(any());
    assertThatThrownBy(
            () ->
                importer.process(
                    dataset, "units.csv", file, APPLY, selected.digest(), null, false, true))
        .hasMessageContaining("Row 3");
    when(writer.existingCodes(eq(dataset), any())).thenReturn(java.util.Set.of("SCI", "BIO"));
    var empty = importer.process(dataset, "units.csv", file, PREVIEW, "", null, false, true);
    assertThatThrownBy(
            () ->
                importer.process(
                    dataset, "units.csv", file, APPLY, empty.digest(), null, false, true))
        .hasMessageContaining("Preview");
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.EnumSource(CatalogueDataset.class)
  void includesEveryValidatedRowWithItsSourceNumberForPaging(CatalogueDataset dataset) {
    when(transactionManager.getTransaction(any()))
        .thenAnswer(call -> new SimpleTransactionStatus());
    var importer = new CatalogueImportService(transactionManager, mock(CatalogueRowWriter.class));
    var file = new StringBuilder(String.join(",", dataset.template.columns())).append("\n\n");
    for (int index = 1; index <= 25; index++) {
      file.append("ROW")
          .append(index)
          .append(",".repeat(dataset.template.columns().size() - 1))
          .append("\n");
    }
    var preview =
        importer.process(
            dataset,
            "records.csv",
            file.toString().getBytes(StandardCharsets.UTF_8),
            PREVIEW,
            "",
            dataset == CatalogueDataset.PLACEMENTS ? matchingScope : null);
    assertThat(preview.rowCount()).isEqualTo(25);
    assertThat(preview.sample()).hasSize(25);
    assertThat(preview.sample().getLast())
        .containsEntry("rowNumber", "27")
        .containsEntry(dataset.template.columns().getFirst(), "ROW25");
  }

  private static byte[] bytes(CatalogueDataset dataset, String row) {
    return (String.join(",", dataset.template.columns()) + "\n" + row + "\n")
        .getBytes(StandardCharsets.UTF_8);
  }
}
