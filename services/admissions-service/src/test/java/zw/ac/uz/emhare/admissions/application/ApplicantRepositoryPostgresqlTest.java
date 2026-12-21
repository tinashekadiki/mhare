package zw.ac.uz.emhare.admissions.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.admissions.domain.model.Applicant;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantRepository;

/**
 * @author Tinashe K
 */
@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(
    properties = {
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "spring.task.scheduling.enabled=false",
      "management.health.rabbit.enabled=false",
      "emhare.messaging.integration-enabled=false"
    })
class ApplicantRepositoryPostgresqlTest {

  @Container
  private static final PostgreSQLContainer POSTGRESQL =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
          .withDatabaseName("emhare_admissions")
          .withUsername("emhare_service")
          .withPassword("emhare_test_password");

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    Flyway.configure()
        .dataSource(POSTGRESQL.getJdbcUrl(), POSTGRESQL.getUsername(), POSTGRESQL.getPassword())
        .locations("classpath:db/migration")
        .load()
        .migrate();
    registry.add("spring.datasource.url", POSTGRESQL::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRESQL::getUsername);
    registry.add("spring.datasource.password", POSTGRESQL::getPassword);
  }

  @Autowired private ApplicantRepository applicantRepository;

  @Autowired
  private zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionCorrectionRegister
      corrections;

  @Test
  void appliesCorrectionScopesBeforeSearchSortAndPaging() {
    var params =
        java.util.Map.of(
            "search",
            "100%_",
            "sort",
            "originalStatus",
            "direction",
            "desc",
            "filter.evidence",
            "review");
    assertEquals(0, corrections.history(UUID.randomUUID(), 0, 25, params).getTotalElements());
    assertEquals(0, corrections.pending("AWAITING_FINANCE", 1, 1, params).totalElements());
    assertEquals(
        0, corrections.pending("AWAITING_REGISTRY", 0, 25, java.util.Map.of()).totalElements());
  }

  @Autowired private MockMvc mockMvc;

  @Autowired private EntityManager entityManager;
  @Autowired private org.springframework.transaction.PlatformTransactionManager transactionManager;

  @Test
  void applicationCreationLockSerializesRequestsForTheSameApplicant() {
    UUID userId = UUID.randomUUID();
    Applicant applicant =
        applicantRepository.saveAndFlush(
            new Applicant(userId, "LOCK" + userId, "LOCAL", "Lock", "Test", "lock@example.test"));
    var transaction =
        new org.springframework.transaction.support.TransactionTemplate(transactionManager);
    try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
      transaction.executeWithoutResult(
          status -> {
            applicantRepository.findByUserIdForApplicationCreation(userId).orElseThrow();
            var competingRequest =
                executor.submit(
                    () ->
                        transaction.executeWithoutResult(
                            otherStatus -> {
                              entityManager
                                  .createNativeQuery("SET LOCAL lock_timeout = '200ms'")
                                  .executeUpdate();
                              applicantRepository.findByUserIdForApplicationCreation(userId);
                            }));
            var failure =
                org.junit.jupiter.api.Assertions.assertThrows(
                    java.util.concurrent.ExecutionException.class,
                    () -> competingRequest.get(5, java.util.concurrent.TimeUnit.SECONDS));
            org.junit.jupiter.api.Assertions.assertInstanceOf(
                org.springframework.dao.PessimisticLockingFailureException.class,
                failure.getCause());
          });
      transaction.executeWithoutResult(
          status ->
              org.junit.jupiter.api.Assertions.assertTrue(
                  applicantRepository.findByUserIdForApplicationCreation(userId).isPresent()));
    } finally {
      applicant.markDeleted(userId);
      applicantRepository.saveAndFlush(applicant);
    }
  }

  @Test
  void applicantRegisterQuerySupportsCaseInsensitivePostgresqlPagination() {
    var applicantPage =
        applicantRepository.findAll(
            ApplicantRepository.registerScope("", null, null),
            PageRequest.of(
                0,
                25,
                Sort.by(
                    Sort.Order.asc("lastName").ignoreCase(),
                    Sort.Order.asc("firstName").ignoreCase(),
                    Sort.Order.asc("applicantNumber"))));

    assertEquals(0, applicantPage.getTotalElements());
    assertEquals(0, applicantPage.getContent().size());
  }

  @Test
  void canonicalSoftDeleteRestrictionAppliesToGeneratedRepositoryQueries() {
    UUID userId = UUID.randomUUID();
    Applicant applicant =
        applicantRepository.saveAndFlush(
            new Applicant(
                userId,
                "EMH-SOFT-DELETE-001",
                "LOCAL",
                "Soft",
                "Deleted",
                "soft-delete@example.test"));

    applicant.markDeleted(UUID.randomUUID());
    applicantRepository.saveAndFlush(applicant);
    entityManager.clear();

    assertFalse(applicantRepository.findById(applicant.getId()).isPresent());
    assertFalse(applicantRepository.findByUserId(userId).isPresent());
  }

  @Test
  void statisticsReaderGetsOneCatalogueEntryAndCannotOpenARegisterOrExport() throws Exception {
    var reader = jwt().authorities(() -> "PERM_ADMISSIONS_REPORT_EXECUTIVE_STATISTICS_READ");
    mockMvc
        .perform(get("/api/admissions/reports/catalogue").with(reader))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].code").value("EXECUTIVE_STATISTICS"));
    mockMvc
        .perform(post("/api/admissions/reports/APPLICANT_REGISTERS/jobs").with(reader))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(
                    "/api/admissions/reports/EXECUTIVE_STATISTICS/jobs/{id}/exports?format=xlsx",
                    UUID.randomUUID())
                .with(reader))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(get("/api/admissions/applicants").with(reader))
        .andExpect(status().isForbidden());
  }

  @Test
  void qualificationClerkCanInspectVerificationQueueWithoutAdmissionDecisionAccess()
      throws Exception {
    var clerk = jwt().authorities(() -> "PERM_ADMISSIONS_QUALIFICATION_VERIFY");
    mockMvc
        .perform(get("/api/admissions/verification-queue").with(clerk))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            get("/api/admissions/verification-queue")
                .with(jwt().authorities(() -> "PERM_ADMISSIONS_CASE_READ")))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(
                    "/api/admissions/applications/"
                        + UUID.randomUUID()
                        + "/choices/"
                        + UUID.randomUUID()
                        + "/decision")
                .with(clerk)
                .contentType("application/json")
                .content(
                    """
                    {"decision":"ADMIT","reason":"Checked the application evidence"}
                    """))
        .andExpect(status().isForbidden());
  }

  @Test
  void caseReaderCanInspectRegisterButCannotChangeAProfileOrExport() throws Exception {
    var reader = jwt().authorities(() -> "PERM_ADMISSIONS_CASE_READ");
    mockMvc.perform(get("/api/admissions/applicants").with(reader)).andExpect(status().isOk());
    mockMvc
        .perform(
            post(
                    "/api/admissions/reports/APPLICANT_REGISTERS/jobs/{id}/exports?format=pdf",
                    UUID.randomUUID())
                .with(reader))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                    "/api/admissions/applicants/" + UUID.randomUUID())
                .with(reader)
                .contentType("application/json")
                .content(
                    """
{"applicantCategoryCode":"LOCAL","firstName":"A","lastName":"B",
 "primaryEmail":"a@example.test","changeReason":"Correct the submitted spelling","expectedVersion":0}
"""))
        .andExpect(status().isForbidden());
  }

  @Test
  void generatesTheAdmissionsOpenApiDocumentFromLiveControllerMappings() throws Exception {
    mockMvc
        .perform(get("/v3/api-docs").with(jwt().authorities(() -> "ROLE_system-admin")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.openapi").value("3.1.0"))
        .andExpect(jsonPath("$.info.title").value("admissions-service API"))
        .andExpect(jsonPath("$.paths['/api/admissions/applications']").exists());
  }
}
