package zw.ac.uz.emhare.admissions.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionQuotaRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationProgrammeChoiceRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicationRepository;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ProgrammeReassignmentEventRepository;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient;
import zw.ac.uz.emhare.admissions.integration.AcademicSetupCatalogueClient.*;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient.*;

/** Actual PostgreSQL queue boundaries and recommendation hand-off. @author Tinashe K */
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Transactional
@AutoConfigureMockMvc
@SpringBootTest(
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false", "spring.task.scheduling.enabled=false",
      "management.health.rabbit.enabled=false", "emhare.messaging.integration-enabled=false"
    })
class AdmissionsWorkflowTasksPostgresqlTest {
  @Container
  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
          .withDatabaseName("emhare_admissions")
          .withUsername("emhare_service")
          .withPassword("emhare_test_password");

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    Flyway.configure()
        .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @Autowired EntityManager entityManager;
  @Autowired ApplicationRepository applications;
  @Autowired AdmissionsRollingWorkflowService workflow;
  @Autowired AdmissionsWorkItemService workItems;
  @Autowired ApplicationProgrammeChoiceRepository choices;
  @Autowired ProgrammeReassignmentEventRepository reassignmentEvents;
  @Autowired AdmissionQuotaRepository admissionQuotas;
  @Autowired PlatformTransactionManager transactionManager;
  @Autowired MockMvc http;
  @MockitoBean CoreIdentityClient coreIdentity;
  @MockitoBean ApplicantApplicationWorkspaceService workspace;
  @MockitoBean AcademicSetupCatalogueClient academicSetup;
  @MockitoBean QualificationEligibilityService eligibility;
  private final UUID actor = UUID.randomUUID();
  private final UUID unit = UUID.randomUUID();
  private static final String REASON =
      "Verified qualification evidence supports this recommendation.";

  @Test
  void httpTaskEndpointUsesTheAuthenticatedScopeAndReturnsServerPagination() throws Exception {
    academicReview(unit);
    academicReview(UUID.randomUUID());
    when(coreIdentity.syncCurrentUser(any())).thenReturn(academicProfile(actor, unit));
    http.perform(
            get("/api/admissions/workflow-tasks")
                .with(
                    staffJwt()
                        .jwt(
                            token ->
                                token
                                    .subject(actor.toString())
                                    .claim(
                                        "realm_access",
                                        Map.of("roles", List.of("admissions-officer")))))
                .param("academicUnitId", UUID.randomUUID().toString())
                .param("size", "1"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.content.length()").value(1))
        .andExpect(jsonPath("$.totalElements").value(1))
        .andExpect(jsonPath("$.size").value(1));
    http.perform(get("/api/admissions/workflow-tasks")).andExpect(status().isUnauthorized());
  }

  @Test
  void recommendationHttpEndpointRemovesTheActionAndRejectsRepeatWrites() throws Exception {
    AcademicReview review = academicReview(unit);
    when(coreIdentity.syncCurrentUser(any())).thenReturn(academicProfile(actor, unit));
    String applicationPath = "/api/admissions/applications/" + review.getApplication().getId();
    String recommendationPath =
        applicationPath
            + "/choices/"
            + review.getProgrammeChoice().getId()
            + "/academic-recommendation";
    String payload = "{\"recommendation\":\"RECOMMEND_ADMIT\",\"reason\":\"" + REASON + "\"}";
    http.perform(
            post(recommendationPath)
                .with(staffJwt().jwt(token -> token.subject(actor.toString())))
                .contentType("application/json")
                .content(payload))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.academicReview.status").value("RECOMMENDED"))
        .andExpect(jsonPath("$.availableActions").isEmpty());
    http.perform(
            get("/api/admissions/workflow-tasks")
                .with(staffJwt().jwt(token -> token.subject(actor.toString()))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalElements").value(0));
    http.perform(
            post(recommendationPath)
                .with(staffJwt().jwt(token -> token.subject(actor.toString())))
                .contentType("application/json")
                .content(payload))
        .andExpect(status().isConflict());
  }

  @Test
  void assignedAcademicQueueIsFilteredBeforePaginationAndSearch() {
    for (int index = 0; index < 13; index++) academicReview(unit);
    academicReview(UUID.randomUUID());
    application(true);
    var profile = academicProfile(actor, unit);
    var first = workItems.listMyTasks(null, 0, 10, profile);
    var second = workItems.listMyTasks(null, 1, 10, profile);
    assertThat(first.totalElements()).isEqualTo(13);
    assertThat(first.totalPages()).isEqualTo(2);
    assertThat(first.content()).hasSize(10);
    assertThat(second.content()).hasSize(3).doesNotContainAnyElementsOf(first.content());
    assertThat(
            workItems
                .listMyTasks(first.content().get(0).applicationNumber(), 0, 10, profile)
                .totalElements())
        .isEqualTo(1);
    assertThat(workItems.listMyTasks(null, -1, 1000, profile).size()).isEqualTo(100);
    assertThat(workItems.listMyTasks(null, 0, 0, profile).size()).isEqualTo(1);
  }

  @ParameterizedTest
  @EnumSource(RecommendationOutcome.class)
  void recommendationRemovesTheAcademicTaskAndHandsItToAdmissions(RecommendationOutcome outcome) {
    AcademicReview review = academicReview(unit);
    var profile = academicProfile(actor, unit);
    assertThat(queue(profile)).containsExactly(review.getApplication());
    workflow.recommend(
        review.getApplication().getId(),
        review.getProgrammeChoice().getId(),
        outcome.name(),
        REASON,
        profile);
    entityManager.flush();
    assertThat(queue(profile)).isEmpty();
    assertThat(queue(academicProfile(UUID.randomUUID(), unit))).isEmpty();
    assertThat(queue(admissionsProfile())).containsExactly(review.getApplication());
    assertThatThrownBy(
            () ->
                workflow.recommend(
                    review.getApplication().getId(),
                    review.getProgrammeChoice().getId(),
                    outcome.name(),
                    REASON,
                    profile))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void onlyAdmissionsCanExplicitlyReopenARecommendedTask() {
    AcademicReview review = academicReview(unit);
    var profile = academicProfile(actor, unit);
    workflow.recommend(
        review.getApplication().getId(),
        review.getProgrammeChoice().getId(),
        "RECOMMEND_ADMIT",
        REASON,
        profile);
    workflow.returnRecommendation(
        review.getApplication().getId(),
        review.getProgrammeChoice().getId(),
        REASON,
        UUID.randomUUID());
    assertThat(queue(profile)).containsExactly(review.getApplication());
    assertThat(queue(admissionsProfile())).isEmpty();
  }

  @Test
  void approvedRejectionRoutesToLowerEligibleChoiceWithCapacityAndPersistsAuditEvidence()
      throws Exception {
    RejectionFixture fixture = recommendedRejection(true);
    entityManager.persist(
        new AdmissionQuota(
            fixture.application().getIntakeId(),
            fixture.lowerChoice().getProgrammeId(),
            fixture.lowerChoice().getProgrammeCode(),
            fixture.lowerChoice().getProgrammeName(),
            "GENERAL",
            1,
            0));
    when(coreIdentity.syncCurrentUser(any())).thenReturn(admissionsProfile());
    http.perform(
            post("/api/admissions/applications/"
                    + fixture.application().getId()
                    + "/choices/"
                    + fixture.rejectedChoice().getId()
                    + "/decision")
                .with(
                    staffJwt()
                        .jwt(
                            token ->
                                token
                                    .subject(actor.toString())
                                    .claim(
                                        "realm_access",
                                        Map.of("roles", List.of("admissions-officer")))))
                .contentType("application/json")
                .content("{\"decision\":\"REJECT\",\"reason\":\"" + REASON + "\"}"))
        .andExpect(status().isOk());
    entityManager.flush();

    assertThat(fixture.rejectedChoice().getChoiceStatus())
        .isEqualTo(ProgrammeChoiceStatus.REJECTED);
    assertThat(fixture.lowerChoice().getChoiceStatus())
        .isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
    assertThat(
            reassignmentEvents.findAllByApplicationIdOrderByRoutedAtAsc(
                fixture.application().getId()))
        .singleElement()
        .satisfies(
            event -> {
              assertThat(event.getOutcome())
                  .isEqualTo(ProgrammeReassignmentOutcome.LOWER_PREFERENCE);
              assertThat(event.getSelectedProgrammeChoice()).isEqualTo(fixture.lowerChoice());
              assertThat(event.getEvidenceJson()).contains("GENERAL", "available");
            });
  }

  @Test
  void approvedRejectionAppendsEligibleInstitutionAlternativeBeyondApplicantChoiceLimit() {
    RejectionFixture fixture = recommendedRejection(false);
    UUID candidateProgrammeId = UUID.randomUUID();
    UUID candidateUnitId = UUID.randomUUID();
    AcademicProgrammeOption candidate =
        new AcademicProgrammeOption(
            candidateProgrammeId,
            "ALT",
            "Alternative Programme",
            "BSc Alternative",
            UUID.randomUUID(),
            "2026",
            candidateUnitId,
            "Alternative Unit",
            6,
            12);
    entityManager.persist(
        new AdmissionQuota(
            fixture.application().getIntakeId(),
            candidateProgrammeId,
            "ALT",
            "Alternative Programme",
            "GENERAL",
            1,
            0));
    AdmissionRequirementSet requirement =
        new AdmissionRequirementSet(
            candidateProgrammeId,
            fixture.application().getApplicationType(),
            fixture.application().getIntakeId(),
            "ALT-2026",
            LocalDate.of(2026, 1, 1),
            null,
            BigDecimal.TEN,
            null,
            null,
            false,
            false,
            null,
            null);
    requirement.approve(actor, Instant.parse("2026-08-01T10:00:00Z"));
    entityManager.persist(requirement);
    when(academicSetup.getAdmissionsIntake(fixture.application().getIntakeId()))
        .thenReturn(
            new AcademicAdmissionsIntake(
                fixture.application().getIntakeId(),
                UUID.randomUUID(),
                "2026",
                "TASK26",
                "Task test intake",
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 12, 31),
                "OPEN",
                1,
                List.of(candidate)));
    when(academicSetup.getProgrammeHierarchy(fixture.rejectedChoice().getProgrammeId()))
        .thenReturn(hierarchy(fixture.rejectedChoice().getProgrammeId(), unit, "TASK"));
    when(academicSetup.getProgrammeHierarchy(candidateProgrammeId))
        .thenReturn(hierarchy(candidateProgrammeId, candidateUnitId, "ALT"));
    when(eligibility.evaluateRequirements(fixture.application(), requirement))
        .thenReturn(
            new QualificationEligibilityService.RequirementEvaluation(
                new BigDecimal("15"), List.of(), List.of(), Map.of("qualified", true)));

    workflow.decide(
        fixture.application().getId(), fixture.rejectedChoice().getId(), "REJECT", REASON, actor);
    entityManager.flush();

    assertThat(choices.findAllByApplicationIdOrderByChoiceRankAsc(fixture.application().getId()))
        .hasSize(2)
        .last()
        .satisfies(
            generated -> {
              assertThat(generated.getProgrammeId()).isEqualTo(candidateProgrammeId);
              assertThat(generated.getChoiceRank()).isEqualTo(2);
              assertThat(generated.getChoiceSource())
                  .isEqualTo(ProgrammeChoiceSource.ADMISSIONS_REASSIGNMENT);
              assertThat(generated.getChoiceStatus())
                  .isEqualTo(ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW);
            });
    assertThat(
            reassignmentEvents.findAllByApplicationIdOrderByRoutedAtAsc(
                fixture.application().getId()))
        .singleElement()
        .extracting(event -> event.getOutcome())
        .isEqualTo(ProgrammeReassignmentOutcome.INSTITUTION_ALTERNATIVE);
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  void generalCapacityLockSerializesConcurrentReassignmentSearches() throws Exception {
    UUID intakeId = UUID.randomUUID();
    TransactionTemplate transactions = new TransactionTemplate(transactionManager);
    transactions.executeWithoutResult(
        status ->
            entityManager.persist(
                new AdmissionQuota(
                    intakeId, UUID.randomUUID(), "LOCK", "Lock test programme", "GENERAL", 1, 0)));
    CountDownLatch firstLockAcquired = new CountDownLatch(1);
    CountDownLatch releaseFirstLock = new CountDownLatch(1);
    CountDownLatch secondAttemptStarted = new CountDownLatch(1);
    try (var executor = Executors.newFixedThreadPool(2)) {
      var first =
          executor.submit(
              () ->
                  transactions.execute(
                      status -> {
                        admissionQuotas.lockGeneralCapacityByIntakeId(intakeId);
                        firstLockAcquired.countDown();
                        try {
                          assertThat(releaseFirstLock.await(5, TimeUnit.SECONDS)).isTrue();
                        } catch (InterruptedException exception) {
                          Thread.currentThread().interrupt();
                          throw new IllegalStateException(exception);
                        }
                        return true;
                      }));
      assertThat(firstLockAcquired.await(5, TimeUnit.SECONDS)).isTrue();
      var second =
          executor.submit(
              () -> {
                secondAttemptStarted.countDown();
                return transactions.execute(
                    status -> !admissionQuotas.lockGeneralCapacityByIntakeId(intakeId).isEmpty());
              });
      assertThat(secondAttemptStarted.await(5, TimeUnit.SECONDS)).isTrue();
      Thread.sleep(150);
      assertThat(second).isNotDone();
      releaseFirstLock.countDown();
      assertThat(first.get(5, TimeUnit.SECONDS)).isTrue();
      assertThat(second.get(5, TimeUnit.SECONDS)).isTrue();
    }
  }

  @Test
  void claimedCancelledCompletedAndOutOfUnitTasksDoNotLeakIntoTheAcademicQueue() {
    var ownClaim = academicReview(unit);
    ownClaim.claim(actor, Instant.now(), ownClaim.getVersion());
    academicReview(unit).claim(UUID.randomUUID(), Instant.now(), 0);
    academicReview(unit).cancel(Instant.now());
    var complete = academicReview(unit);
    complete.claim(actor, Instant.now(), 0);
    complete.markRecommended(actor, 0);
    complete.complete(Instant.now());
    academicReview(UUID.randomUUID());
    assertThat(queue(academicProfile(actor, unit))).containsExactly(ownClaim.getApplication());
  }

  @Test
  void admissionsReceivesSubmittedApplicationsButNotDraftsOrWorkStillWithAcademicStaff() {
    var submitted = application(true);
    application(false);
    academicReview(unit);
    assertThat(queue(admissionsProfile())).containsExactly(submitted);
  }

  @Test
  void missingInactiveUnscopedAndUnpermittedProfilesFailClosed() {
    academicReview(unit);
    application(true);
    var active = academicProfile(actor, unit);
    assertThat(queue(null)).isEmpty();
    assertThat(queue(new CoreCurrentUserProfile(null, null))).isEmpty();
    assertThat(
            queue(
                new CoreCurrentUserProfile(
                    new CoreUserSummary(
                        null, null, "staff", "staff@example.test", "Staff", "ACTIVE"),
                    active.roleAssignments(),
                    List.of(),
                    active.effectivePermissionCodes(),
                    true)))
        .isEmpty();
    assertThat(
            queue(
                new CoreCurrentUserProfile(
                    new CoreUserSummary(
                        actor, null, "staff", "staff@example.test", "Staff", "DISABLED"),
                    active.roleAssignments(),
                    List.of(),
                    active.effectivePermissionCodes(),
                    true)))
        .isEmpty();
    assertThat(queue(new CoreCurrentUserProfile(active.user(), null, List.of(), null, true)))
        .isEmpty();
    assertThat(
            queue(
                new CoreCurrentUserProfile(
                    active.user(), List.of(), List.of(), active.effectivePermissionCodes(), true)))
        .isEmpty();
    assertThat(
            queue(
                new CoreCurrentUserProfile(
                    active.user(),
                    List.of(
                        new CoreRoleAssignmentSummary(
                            UUID.randomUUID(),
                            UUID.randomUUID(),
                            "ADMISSIONS_OFFICER",
                            "Officer",
                            unit)),
                    List.of(),
                    active.effectivePermissionCodes(),
                    true)))
        .isEmpty();
    assertThat(queue(academicProfile(actor, null))).isEmpty();
  }

  private List<Application> queue(CoreCurrentUserProfile profile) {
    entityManager.flush();
    return applications
        .findAll(
            AdmissionsWorkflowTaskScope.forProfile(profile), PageRequest.of(0, 100, Sort.by("id")))
        .getContent();
  }

  private CoreCurrentUserProfile academicProfile(UUID userId, UUID academicUnitId) {
    return new CoreCurrentUserProfile(
        new CoreUserSummary(
            userId, userId, "academic", "academic@example.test", "Academic Staff", "ACTIVE"),
        List.of(
            new CoreRoleAssignmentSummary(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "ACADEMIC_UNIT_STAFF",
                "Academic Unit Staff",
                academicUnitId)),
        List.of(),
        List.of("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"),
        true);
  }

  private CoreCurrentUserProfile admissionsProfile() {
    return new CoreCurrentUserProfile(
        academicProfile(actor, unit).user(),
        List.of(),
        List.of(),
        List.of("ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_DECISION_MAKE"),
        true);
  }

  private Application application(boolean submitted) {
    return application(submitted, 3);
  }

  private Application application(boolean submitted, int maximumProgrammeChoices) {
    String reference = "TASK" + UUID.randomUUID().toString().replace("-", "");
    Applicant applicant =
        new Applicant(
            UUID.randomUUID(),
            reference,
            "LOCAL",
            "Task",
            "Applicant",
            reference + "@example.test");
    entityManager.persist(applicant);
    ApplicationType type = new ApplicationType(reference, "Task application", false, false);
    entityManager.persist(type);
    Application application =
        new Application(
            UUID.randomUUID(),
            "TASK26",
            "Task test intake",
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 12, 31),
            maximumProgrammeChoices,
            applicant,
            type,
            reference,
            false);
    if (submitted) application.submit(REASON);
    entityManager.persist(application);
    return application;
  }

  private AcademicReview academicReview(UUID recommendationUnit) {
    Application application = application(false);
    ApplicationProgrammeChoice choice =
        new ApplicationProgrammeChoice(
            application,
            new ProgrammeSelectionSnapshot(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "TASK",
                "Task programme",
                "BSc",
                unit,
                "Task unit",
                "2026"),
            1);
    choice.recordEvaluation(EvaluationStatus.ELIGIBLE, REASON);
    entityManager.persist(choice);
    entityManager.flush();
    application.submit(REASON);
    application.moveToUnderReview(actor, REASON);
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    choice.enterAcademicReview();
    AcademicReview review =
        new AcademicReview(
            application,
            choice,
            unit,
            "TASK",
            "Task unit",
            recommendationUnit,
            "TASK",
            "Task review unit",
            "[]");
    entityManager.persist(review);
    return review;
  }

  private RejectionFixture recommendedRejection(boolean includeLowerChoice) {
    Application application = application(false, includeLowerChoice ? 3 : 1);
    ApplicationProgrammeChoice rejected = programmeChoice(application, 1, "FIRST", unit);
    ApplicationProgrammeChoice lower =
        includeLowerChoice ? programmeChoice(application, 2, "LOWER", UUID.randomUUID()) : null;
    entityManager.flush();
    application.submit(REASON);
    application.moveToUnderReview(actor, REASON);
    application.applyEvaluationOutcome(true, true, REASON);
    application.enterAcademicReview(REASON);
    rejected.enterAcademicReview();
    AcademicReview currentReview = review(application, rejected, unit);
    currentReview.claim(actor, Instant.parse("2026-08-20T10:00:00Z"), 0);
    AcademicRecommendation recommendation =
        new AcademicRecommendation(
            currentReview,
            1,
            RecommendationOutcome.RECOMMEND_REJECT,
            REASON,
            actor,
            Instant.parse("2026-08-20T10:01:00Z"));
    entityManager.persist(recommendation);
    currentReview.markRecommended(actor, currentReview.getVersion());
    if (lower != null) review(application, lower, lower.getOwningAcademicUnitId());
    return new RejectionFixture(application, rejected, lower);
  }

  private ApplicationProgrammeChoice programmeChoice(
      Application application, int rank, String code, UUID owningUnitId) {
    ApplicationProgrammeChoice choice =
        new ApplicationProgrammeChoice(
            application,
            new ProgrammeSelectionSnapshot(
                UUID.randomUUID(),
                UUID.randomUUID(),
                code,
                code + " Programme",
                "BSc " + code,
                owningUnitId,
                code + " Unit",
                "2026"),
            rank);
    choice.recordEvaluation(EvaluationStatus.ELIGIBLE, REASON);
    entityManager.persist(choice);
    return choice;
  }

  private AcademicReview review(
      Application application, ApplicationProgrammeChoice choice, UUID recommendationUnit) {
    AcademicReview review =
        new AcademicReview(
            application,
            choice,
            choice.getOwningAcademicUnitId(),
            choice.getProgrammeCode(),
            choice.getOwningAcademicUnitName(),
            recommendationUnit,
            choice.getProgrammeCode(),
            choice.getOwningAcademicUnitName(),
            "[]");
    entityManager.persist(review);
    return review;
  }

  private ProgrammeHierarchyResolution hierarchy(UUID programmeId, UUID ownerId, String code) {
    AcademicUnitHierarchyNode owner =
        new AcademicUnitHierarchyNode(
            ownerId,
            UUID.randomUUID(),
            "FACULTY",
            null,
            code,
            code + " Unit",
            "ACTIVE",
            null,
            null,
            0);
    return new ProgrammeHierarchyResolution(
        programmeId, code, code + " Programme", owner, owner, List.of(owner));
  }

  private record RejectionFixture(
      Application application,
      ApplicationProgrammeChoice rejectedChoice,
      ApplicationProgrammeChoice lowerChoice) {}

  /**
   * ADR-0023: MockMvc's jwt() bypasses the token converter, so the caller's permissions are set
   * here as the converter would from Core.
   */
  private static org.springframework.security.test.web.servlet.request
          .SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor
      staffJwt() {
    return jwt()
        .authorities(
            new SimpleGrantedAuthority("ROLE_admissions-officer"),
            new SimpleGrantedAuthority("PERM_ADMISSIONS_APPLICATION_REVIEW"),
            new SimpleGrantedAuthority("PERM_ADMISSIONS_ACADEMIC_UNIT_RECOMMEND"),
            new SimpleGrantedAuthority("PERM_ADMISSIONS_DECISION_MAKE"),
            new SimpleGrantedAuthority("PERM_ADMISSIONS_ELIGIBILITY_REVIEW"));
  }
}
