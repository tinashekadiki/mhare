package zw.ac.uz.emhare.admissions.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.admissions.domain.model.Applicant;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.ApplicantRepository;
import zw.ac.uz.emhare.common.security.permission.EffectivePermissionSource;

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
  @Autowired private Converter<Jwt, JwtAuthenticationToken> jwtAuthenticationConverter;
  @MockitoBean private EffectivePermissionSource permissionSource;

  @Test
  void applicationTypeRegisterAndLookupFollowActiveGrantsEvenWithPartialOrExpiredTokenRoles()
      throws Exception {
    var officer = staffToken("emhare-role-academic-unit-staff");
    var reviewer = staffToken("emhare-role-admissions-officer");
    var review = Set.of("ADMISSIONS_APPLICATION_REVIEW");
    var setup = Set.of("ADMISSIONS_APPLICATION_REVIEW", "ADMISSIONS_SETUP_MANAGE");
    var catalogue = Map.of("ACADEMIC_UNIT_STAFF", review, "ADMISSIONS_OFFICER", setup);
    when(permissionSource.rolePermissionMap(officer)).thenReturn(catalogue);
    when(permissionSource.userPermissions(officer)).thenReturn(setup);
    when(permissionSource.userPermissions(reviewer)).thenReturn(review);
    for (String path :
        List.of(
            "/api/admissions/registers/applicationTypes",
            "/api/admissions/lookups/applicationTypes")) {
      mockMvc
          .perform(get(path).with(authentication(jwtAuthenticationConverter.convert(officer))))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.items").isArray());
      mockMvc
          .perform(get(path).with(authentication(jwtAuthenticationConverter.convert(reviewer))))
          .andExpect(status().isForbidden());
    }
  }

  private Jwt staffToken(String projectedRole) {
    String subject = UUID.randomUUID().toString();
    return Jwt.withTokenValue(subject)
        .header("alg", "none")
        .subject(subject)
        .claim("preferred_username", subject)
        .claim(
            "resource_access",
            Map.of("emhare-authorization", Map.of("roles", List.of(projectedRole))))
        .build();
  }

  @Autowired private AdmissionsIdentifierGenerator numbers;
  @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

  @Test
  void applicationNumbersShareAnIntakeYearSeriesAndExpandOnlyAfterExhaustion() throws Exception {
    String path = "/api/admissions/defaults/application-number";
    var manager = jwt().authorities(() -> "PERM_ADMISSIONS_SETUP_MANAGE");
    String change =
        """
        {"prefix":"UZ","sequenceDigits":3,"version":0}
        """;
    mockMvc.perform(get(path).with(jwt())).andExpect(status().isForbidden());
    mockMvc
        .perform(put(path).with(jwt()).contentType("application/json").content(change))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(get(path).with(manager))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.prefix").value("A"))
        .andExpect(jsonPath("$.sequenceDigits").value(5))
        .andExpect(jsonPath("$.version").value(0));
    assertEquals("A2700001", numbers.nextApplicationNumber(2027));
    assertEquals("A2700002", numbers.nextApplicationNumber(2027));
    assertEquals("A0800001", numbers.nextApplicationNumber(2008));
    jdbc.update("update application_number_counters set last_value=99998 where series='A27'");
    assertEquals("A2799999", numbers.nextApplicationNumber(2027));
    assertEquals("A27100000", numbers.nextApplicationNumber(2027));
    for (String invalid :
        java.util.List.of(
            change.replace("UZ", "U1"),
            change.replace(":3", ":0"),
            change.replace(":3", ":13"),
            change.replace(",\"version\":0", ""))) {
      mockMvc
          .perform(put(path).with(manager).contentType("application/json").content(invalid))
          .andExpect(status().isBadRequest());
    }
    mockMvc
        .perform(put(path).with(manager).contentType("application/json").content(change))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(1));
    mockMvc
        .perform(put(path).with(manager).contentType("application/json").content(change))
        .andExpect(status().isConflict());
    assertEquals("UZ27001", numbers.nextApplicationNumber(2027));
    assertEquals(
        1,
        jdbc.queryForObject(
            "select count(*) from application_number_defaults_aud where prefix='UZ'",
            Integer.class));
    mockMvc
        .perform(
            put(path)
                .with(manager)
                .contentType("application/json")
                .content(change.replace("UZ", "A").replace(":0", ":1")))
        .andExpect(status().isOk());
    assertEquals("A27100001", numbers.nextApplicationNumber(2027));

    var transaction =
        new org.springframework.transaction.support.TransactionTemplate(transactionManager);
    transaction.executeWithoutResult(
        status -> {
          assertEquals("A28001", numbers.nextApplicationNumber(2028));
          status.setRollbackOnly();
        });
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
      var assignments = new java.util.ArrayList<java.util.concurrent.Future<String>>();
      for (int index = 0; index < 4; index++)
        assignments.add(pool.submit(() -> numbers.nextApplicationNumber(2028)));
      var results = new java.util.HashSet<String>();
      for (var assignment : assignments)
        results.add(assignment.get(10, java.util.concurrent.TimeUnit.SECONDS));
      assertEquals(java.util.Set.of("A28001", "A28002", "A28003", "A28004"), results);
    }
  }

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

  @Test
  @org.springframework.transaction.annotation.Transactional
  void normalizedIdentityIsUniqueEvenAcrossDocumentTypes() {
    var person =
        new Applicant(
            UUID.randomUUID(), "A999992", "LOCAL", "Test", "Person", "local@example.test");
    person.recordNationalIdNumber("63 1234567a01");
    assertEquals("63-1234567-A-01", person.getNationalIdNumber());
    applicantRepository.saveAndFlush(person);
    org.junit.jupiter.api.Assertions.assertTrue(
        applicantRepository.identityInUse(UUID.randomUUID(), "63-1234567-a-01"));
    assertFalse(applicantRepository.identityInUse(person.getId(), "631234567A01"));
    var other =
        new Applicant(
            UUID.randomUUID(), "A999993", "SADC", "Another", "Person", "other@example.test");
    org.springframework.test.util.ReflectionTestUtils.setField(
        other, "passportNumber", "631234567A01");
    org.junit.jupiter.api.Assertions.assertThrows(
        org.springframework.dao.DataIntegrityViolationException.class,
        () -> applicantRepository.saveAndFlush(other));
  }

  @Test
  void rejectsMalformedNationalIds() {
    var person =
        new Applicant(UUID.randomUUID(), "A999991", "LOCAL", "Test", "Person", "test@example.test");
    for (var invalid :
        java.util.List.of(
            "6-123456-A-01",
            "63-12345-A-01",
            "63-12345678-A-01",
            "63-123456-0-01",
            "63-123456-A-1")) {
      org.junit.jupiter.api.Assertions.assertThrows(
          IllegalArgumentException.class, () -> person.recordNationalIdNumber(invalid));
    }
  }
}
