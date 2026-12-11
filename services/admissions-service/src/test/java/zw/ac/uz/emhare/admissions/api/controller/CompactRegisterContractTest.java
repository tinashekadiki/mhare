package zw.ac.uz.emhare.admissions.api.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import zw.ac.uz.emhare.admissions.application.AdmissionsWorkItemService;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionDecisionCorrection;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionOffer;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionQualificationRequirementGroup;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionQualificationRequirementItem;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionRequirementSet;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionSubject;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionSubjectRequirement;
import zw.ac.uz.emhare.admissions.domain.model.Applicant;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeDocumentRequirement;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeSection;
import zw.ac.uz.emhare.admissions.domain.model.GradingScaleValue;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.testsupport.registers.CompactRegisterContract;

/**
 * @author Tinashe K
 */
class CompactRegisterContractTest {
  @Test
  void routesKnownRegisterRecordsToTheirServiceProjection() throws Exception {
    EntityManager manager = mock(EntityManager.class);
    CompactRegisterContract.verify(
        new CompactRegisterController(
            manager, mock(AdmissionsWorkItemService.class), mock(CoreIdentityClient.class)),
        manager,
        "/api/admissions/compact-records",
        Map.ofEntries(
            Map.entry("applicants", Applicant.class),
            Map.entry("applications", Application.class),
            Map.entry("admission-requirement-sets", AdmissionRequirementSet.class),
            Map.entry("admission-subject-requirements", AdmissionSubjectRequirement.class),
            Map.entry(
                "admission-qualification-groups", AdmissionQualificationRequirementGroup.class),
            Map.entry("admission-qualification-items", AdmissionQualificationRequirementItem.class),
            Map.entry("application-types", ApplicationType.class),
            Map.entry("application-type-sections", ApplicationTypeSection.class),
            Map.entry(
                "application-document-requirements", ApplicationTypeDocumentRequirement.class),
            Map.entry("admission-offers", AdmissionOffer.class),
            Map.entry("qualification-subjects", AdmissionSubject.class),
            Map.entry("qualification-grade-values", GradingScaleValue.class)));
  }

  @Test
  void keepsCorrectionDetailsWithTheCurrentOrPreviouslyAcknowledgedServiceOwner() {
    EntityManager manager = mock(EntityManager.class);
    var controller =
        new CompactRegisterController(
            manager, mock(AdmissionsWorkItemService.class), mock(CoreIdentityClient.class));
    UUID correctionId = UUID.randomUUID();
    UUID applicationId = UUID.randomUUID();
    var correction = mock(AdmissionDecisionCorrection.class);
    when(manager.find(AdmissionDecisionCorrection.class, correctionId)).thenReturn(correction);
    when(correction.applicationId()).thenReturn(applicationId);
    when(manager.find(Application.class, applicationId)).thenReturn(mock(Application.class));
    when(correction.state()).thenReturn("AWAITING_REGISTRY");
    assertEquals(
        "AWAITING_REGISTRY", controller.readRegistryHandoff(correctionId, false).details().title());
    assertThrows(
        ResponseStatusException.class, () -> controller.readFinanceHandoff(correctionId, false));

    when(correction.state()).thenReturn("AWAITING_FINANCE");
    when(correction.acknowledgement(true))
        .thenReturn(mock(AdmissionDecisionCorrection.Acknowledgement.class));
    assertEquals(
        "AWAITING_FINANCE", controller.readRegistryHandoff(correctionId, false).details().title());
    assertEquals(
        "AWAITING_FINANCE", controller.readFinanceHandoff(correctionId, false).details().title());

    when(correction.getDeletedAt()).thenReturn(Instant.parse("2026-12-11T08:00:00Z"));
    assertThrows(
        ResponseStatusException.class, () -> controller.readFinanceHandoff(correctionId, false));
    when(correction.getDeletedAt()).thenReturn(null);

    when(manager.find(Application.class, applicationId)).thenReturn(null);
    assertThrows(
        ResponseStatusException.class, () -> controller.readFinanceHandoff(correctionId, false));
    assertThrows(
        ResponseStatusException.class,
        () -> controller.readFinanceHandoff(UUID.randomUUID(), false));
  }
}
