package zw.ac.uz.emhare.admissions.api.controller;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import zw.ac.uz.emhare.admissions.application.AdmissionsRollingWorkflowService;
import zw.ac.uz.emhare.admissions.application.AdmissionsWorkItemService;
import zw.ac.uz.emhare.admissions.application.DirectAdmissionOfferService;
import zw.ac.uz.emhare.admissions.application.DirectAdmissionOfferService.DocumentGenerationResult;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.CoreUserSummary;

/**
 * @author Tinashe K
 */
class AdmissionsRollingWorkflowControllerOfferTest {
  @Test
  void forwardsTheAuthenticatedBearerTokenToGovernedGeneration() {
    CoreIdentityClient core = mock(CoreIdentityClient.class);
    DirectAdmissionOfferService offers = mock(DirectAdmissionOfferService.class);
    UUID offerId = UUID.randomUUID();
    UUID actorId = UUID.randomUUID();
    JwtAuthenticationToken authentication = jwtAuthentication("signed-token");
    CoreCurrentUserProfile profile = profile(actorId);
    DocumentGenerationResult expected = mock(DocumentGenerationResult.class);
    when(core.syncCurrentUser(authentication)).thenReturn(profile);
    when(offers.generate(offerId, actorId, "Bearer signed-token")).thenReturn(expected);
    AdmissionsRollingWorkflowController controller = controller(core, offers);

    assertSame(expected, controller.generateDocument(authentication, offerId));
    verify(offers).generate(offerId, actorId, "Bearer signed-token");
  }

  @Test
  void scopesStatusAndHistoryToTheAuthenticatedCaseReader() {
    var core = mock(CoreIdentityClient.class);
    var service = mock(AdmissionsWorkItemService.class);
    var authentication = jwtAuthentication("signed-token");
    var profile = profile(UUID.randomUUID());
    when(core.syncCurrentUser(authentication)).thenReturn(profile);
    var controller = new AdmissionsRollingWorkflowController(service, null, core, null, null, null);
    var application = UUID.randomUUID();
    var offer = UUID.randomUUID();
    var document = UUID.randomUUID();
    controller.offerDocument(authentication, application, offer, document);
    controller.offerDocuments(authentication, application, offer, 1, 25);
    verify(service).offerDocument(application, offer, document, profile);
    verify(service).offerDocuments(application, offer, 1, 25, profile);
  }

  @Test
  void rejectsNonJwtGenerationContexts() {
    CoreIdentityClient core = mock(CoreIdentityClient.class);
    DirectAdmissionOfferService offers = mock(DirectAdmissionOfferService.class);
    Authentication authentication = mock(Authentication.class);
    when(core.syncCurrentUser(authentication)).thenReturn(profile(UUID.randomUUID()));

    assertThrows(
        IllegalStateException.class,
        () -> controller(core, offers).generateDocument(authentication, UUID.randomUUID()));
  }

  @Test
  void verificationRecheckRefreshesEvidenceThenAdvancesAsTheActingReviewer() throws Exception {
    var core = mock(CoreIdentityClient.class);
    var workItems = mock(AdmissionsWorkItemService.class);
    var workflow = mock(AdmissionsRollingWorkflowService.class);
    var authentication = jwtAuthentication("signed-token");
    var profile = profile(UUID.randomUUID());
    var applicationId = UUID.randomUUID();
    var result =
        mock(zw.ac.uz.emhare.admissions.application.AdmissionsWorkItemViews.WorkItemCase.class);
    when(core.syncCurrentUser(authentication)).thenReturn(profile);
    when(workItems.get(applicationId, profile)).thenReturn(result);
    var controller =
        new AdmissionsRollingWorkflowController(
            workItems,
            workflow,
            core,
            mock(DirectAdmissionOfferService.class),
            mock(
                zw.ac.uz.emhare.admissions.application.ApplicationIntakeAcademicYearBackfill.class),
            null);
    assertSame(result, controller.recheckVerification(authentication, applicationId));
    var order = org.mockito.Mockito.inOrder(workItems, workflow);
    order.verify(workItems).prepareVerification(applicationId, profile);
    order.verify(workflow).advance(applicationId, profile.user().id());
    order.verify(workItems).get(applicationId, profile);
    var security =
        AdmissionsRollingWorkflowController.class
            .getMethod("recheckVerification", Authentication.class, UUID.class)
            .getAnnotation(zw.ac.uz.emhare.common.security.permission.DeclaresPermissions.class);
    org.assertj.core.api.Assertions.assertThat(security.value())
        .contains(
            "ADMISSIONS_APPLICATION_REVIEW",
            "ADMISSIONS_QUALIFICATION_VERIFY",
            "ADMISSIONS_RESEARCH_QUALIFICATION_VERIFY");
  }

  @Test
  void programmeAssignmentActsAsTheAuthenticatedOfficerAndReturnsTheRefreshedCase()
      throws Exception {
    var core = mock(CoreIdentityClient.class);
    var workItems = mock(AdmissionsWorkItemService.class);
    var assignments =
        mock(zw.ac.uz.emhare.admissions.application.AdmissionsProgrammeAssignmentService.class);
    var authentication = jwtAuthentication("signed-token");
    var profile = profile(UUID.randomUUID());
    var applicationId = UUID.randomUUID();
    var programmeId = UUID.randomUUID();
    var entryOption = UUID.randomUUID();
    var result =
        mock(zw.ac.uz.emhare.admissions.application.AdmissionsWorkItemViews.WorkItemCase.class);
    when(core.syncCurrentUser(authentication)).thenReturn(profile);
    when(workItems.get(applicationId, profile)).thenReturn(result);
    var controller =
        new AdmissionsRollingWorkflowController(workItems, null, core, null, null, assignments);
    var request =
        new zw.ac.uz.emhare.admissions.api.model.RollingAdmissionsRequests
            .ProgrammeAssignmentRequest(
            programmeId, java.util.List.of(entryOption), "Applicant counselled to change.");

    assertSame(result, controller.assignProgramme(authentication, applicationId, request));
    verify(assignments)
        .assign(
            applicationId,
            programmeId,
            java.util.List.of(entryOption),
            "Applicant counselled to change.",
            profile.user().id());
    var permission =
        AdmissionsRollingWorkflowController.class
            .getMethod(
                "assignProgramme",
                Authentication.class,
                UUID.class,
                zw.ac.uz.emhare.admissions.api.model.RollingAdmissionsRequests
                    .ProgrammeAssignmentRequest.class)
            .getAnnotation(zw.ac.uz.emhare.common.security.permission.RequiresPermission.class);
    org.assertj.core.api.Assertions.assertThat(permission.value())
        .isEqualTo("ADMISSIONS_PROGRAMME_ASSIGN");
  }

  private AdmissionsRollingWorkflowController controller(
      CoreIdentityClient core, DirectAdmissionOfferService offers) {
    return new AdmissionsRollingWorkflowController(
        mock(AdmissionsWorkItemService.class),
        mock(AdmissionsRollingWorkflowService.class),
        core,
        offers,
        mock(zw.ac.uz.emhare.admissions.application.ApplicationIntakeAcademicYearBackfill.class),
        null);
  }

  private JwtAuthenticationToken jwtAuthentication(String tokenValue) {
    Jwt jwt =
        Jwt.withTokenValue(tokenValue)
            .header("alg", "none")
            .subject("user")
            .issuedAt(Instant.parse("2028-01-10T08:00:00Z"))
            .expiresAt(Instant.parse("2028-01-10T09:00:00Z"))
            .build();
    return new JwtAuthenticationToken(jwt);
  }

  private CoreCurrentUserProfile profile(UUID actorId) {
    return new CoreCurrentUserProfile(
        new CoreUserSummary(
            actorId, UUID.randomUUID(), "user", "user@example.test", "User", "ACTIVE"),
        List.of(),
        List.of(),
        List.of(),
        true);
  }
}
