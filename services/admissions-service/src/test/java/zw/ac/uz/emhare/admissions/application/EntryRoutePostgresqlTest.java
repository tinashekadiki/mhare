package zw.ac.uz.emhare.admissions.application;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionSubject;
import zw.ac.uz.emhare.admissions.domain.model.Applicant;
import zw.ac.uz.emhare.admissions.domain.model.Application;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.EntryType;
import zw.ac.uz.emhare.admissions.domain.model.ExamBody;
import zw.ac.uz.emhare.admissions.domain.model.SubjectLevel;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.admissions.integration.DocumentsReportingClient;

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
class EntryRoutePostgresqlTest {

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

  @Autowired EntityManager entityManager;
  @Autowired MockMvc mockMvc;

  @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
  zw.ac.uz.emhare.common.security.permission.PortalAccessGuard portal;

  @MockitoBean CoreIdentityClient identity;
  @MockitoBean DocumentsReportingClient documents;

  @Test
  @org.springframework.transaction.annotation.Transactional
  void normalEntryRecalculatesTheBestThreeAcrossExamYearsAfterEditingAndReloading()
      throws Exception {
    UUID ownerId = UUID.randomUUID(), countryId = UUID.randomUUID(), documentId = UUID.randomUUID();
    var applicant =
        new Applicant(ownerId, "ATTEST01", "LOCAL", "Applicant", "Example", "entry@example.test");
    var type = new ApplicationType("UGTEST", "Undergraduate test", false, false);
    entityManager.persist(applicant);
    entityManager.persist(type);
    var draft =
        new Application(
            UUID.randomUUID(),
            "TEST27",
            "Test intake",
            LocalDate.of(2027, 1, 1),
            LocalDate.of(2027, 12, 31),
            3,
            applicant,
            type,
            "TEST27",
            false);
    draft.recordEntryType(EntryType.NORMAL);
    entityManager.persist(draft);
    var examBody = new ExamBody("ZIMSEC-TEST", "ZIMSEC test", countryId);
    entityManager.persist(examBody);
    var rows = new java.util.ArrayList<Map<String, Object>>();
    int index = 0;
    for (String grade : List.of("B", "C", "D", "A")) {
      var subject =
          new AdmissionSubject(
              "TEST" + index, "Sample " + index, SubjectLevel.A_LEVEL, "SCIENCE", true);
      entityManager.persist(subject);
      rows.add(
          Map.of(
              "examBodyId",
              examBody.getId(),
              "yearWritten",
              index++ % 2 == 0 ? 2024 : 2025,
              "subjectId",
              subject.getId(),
              "grade",
              grade));
    }
    entityManager.flush();
    UUID id = draft.getId();
    entityManager.clear();
    var upload =
        new DocumentsReportingClient.UploadedDocumentSnapshot(
            documentId,
            "APPLICATION",
            id,
            "A_LEVEL",
            "results.pdf",
            "application/pdf",
            100L,
            "digest",
            ownerId,
            java.time.Instant.now(),
            "PENDING",
            null,
            null,
            null,
            null,
            null,
            "COMPLETED",
            0L);
    when(documents.getUploadedDocument(documentId)).thenReturn(upload);
    when(documents.getUploadedDocuments("APPLICATION", id, List.of(documentId)))
        .thenReturn(List.of(upload));
    org.mockito.Mockito.doReturn("APPLICANT")
        .when(portal)
        .portal(org.mockito.ArgumentMatchers.any());
    when(identity.syncCurrentUser(org.mockito.ArgumentMatchers.any()))
        .thenReturn(
            new CoreIdentityClient.CoreCurrentUserProfile(
                new CoreIdentityClient.CoreUserSummary(
                    ownerId,
                    UUID.randomUUID(),
                    "registered",
                    "entry@example.test",
                    "Applicant Example",
                    "ACTIVE"),
                List.of()));
    String path = "/api/admissions/applications/" + id;
    var mapper = new tools.jackson.databind.ObjectMapper();
    var payload = new java.util.LinkedHashMap<String, Object>();
    payload.put("level", "A_LEVEL");
    payload.put(
        "school",
        Map.of(
            "schoolName",
            "Example",
            "countryCode",
            "ZW",
            "startedOn",
            "2020-01-01",
            "endedOn",
            "2025-12-31",
            "expectedVersion",
            0));
    payload.put("countryId", countryId);
    payload.put("documentId", documentId);
    payload.put("versions", Map.of());
    payload.put("results", rows);
    for (int revision = 0; revision < 2; revision++) {
      if (revision == 1) {
        var replacement = new java.util.HashMap<>(rows.get(2));
        replacement.put("grade", "A");
        rows.set(2, replacement);
      }
      int expected = revision == 0 ? 12 : 14;
      mockMvc
          .perform(
              put(path + "/qualification-stage")
                  .with(jwt())
                  .contentType("application/json")
                  .content(mapper.writeValueAsString(payload)))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.application.entryType").value("NORMAL"))
          .andExpect(jsonPath("$.application.calculatedTotalPoints").value(expected))
          .andExpect(jsonPath("$.qualifications.length()").value(2))
          .andExpect(jsonPath("$.schoolsAttended.length()").value(1));
      entityManager.flush();
      entityManager.clear();
      var response =
          mockMvc
              .perform(get(path + "/workspace").with(jwt()))
              .andExpect(status().isOk())
              .andExpect(jsonPath("$.application.calculatedTotalPoints").value(expected))
              .andExpect(jsonPath("$.qualifications[0].yearWritten").value(2025))
              .andExpect(jsonPath("$.qualifications[1].yearWritten").value(2024))
              .andExpect(jsonPath("$.qualifications[0].results.length()").value(2))
              .andExpect(jsonPath("$.qualifications[1].results.length()").value(2))
              .andExpect(
                  jsonPath("$.sections[?(@.code == 'QUALIFICATIONS')].status")
                      .value(org.hamcrest.Matchers.hasItem("IN_PROGRESS")))
              .andReturn()
              .getResponse()
              .getContentAsString();
      var saved = mapper.readTree(response);
      payload.put("schoolId", saved.get("schoolsAttended").get(0).get("id").asString());
      var versions = new java.util.HashMap<String, Long>();
      for (var sitting : saved.get("qualifications"))
        versions.put(sitting.get("id").asString(), sitting.get("version").asLong());
      payload.put("versions", versions);
    }
  }
}
