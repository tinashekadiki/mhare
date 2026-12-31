package zw.ac.uz.emhare.communications;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.communications.media.infrastructure.CommunicationMediaStorage;

/** End-to-end HTTP proof for editorial governance and public publication. @author Tinashe K */
@Testcontainers
@AutoConfigureMockMvc
@SpringBootTest(
    properties = {
      "eureka.client.enabled=false",
      "spring.flyway.locations=classpath:db/migration,classpath:db/events-test",
      "spring.cloud.discovery.enabled=false",
      "management.tracing.enabled=false"
    })
class CommunicationHttpWorkflowIntegrationTest {

  @Container
  private static final PostgreSQLContainer POSTGRESQL =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"))
          .withDatabaseName("emhare_communications")
          .withUsername("emhare_service")
          .withPassword("emhare_test_password");

  private static final UUID AUTHOR_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
  private static final UUID APPROVER_ID = UUID.fromString("20000000-0000-0000-0000-000000000002");
  private static final UUID READER_ID = UUID.fromString("30000000-0000-0000-0000-000000000003");

  @DynamicPropertySource
  static void databaseProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRESQL::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRESQL::getUsername);
    registry.add("spring.datasource.password", POSTGRESQL::getPassword);
  }

  private final Instant eventStart = Instant.now().plus(Duration.ofDays(1));
  private final Instant eventEnd = eventStart.plus(Duration.ofHours(6));

  @Autowired private MockMvc mockMvc;

  @Autowired
  private zw.ac.uz.emhare.communications.content.infrastructure.persistence
          .CommunicationWorkflowEventRepository
      workflowEvents;

  @Autowired private ObjectMapper objectMapper;

  @MockitoBean private CommunicationMediaStorage mediaStorage;

  @BeforeEach
  void configureMediaStorage() {
    when(mediaStorage.maximumBytes()).thenReturn(10_485_760L);
    when(mediaStorage.read(anyString())).thenReturn("image".getBytes(StandardCharsets.UTF_8));
  }

  @Test
  void testGatewayPublishesReadableSampleItems() throws Exception {
    MvcResult response =
        mockMvc
            .perform(get("/api/communications/public/home"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.featuredCampaign.slug").value("demo-registration-2027"))
            .andExpect(jsonPath("$.serviceCards[0].title").value("Registration"))
            .andExpect(jsonPath("$.serviceCards[2].externalUrl").value("/mhare/applicant"))
            .andExpect(jsonPath("$.serviceCards[3].title").value("Graduation"))
            .andExpect(jsonPath("$.urgentNotices.length()").value(5))
            .andExpect(jsonPath("$.latestNews.length()").value(6))
            .andReturn();
    JsonNode home = objectMapper.readTree(response.getResponse().getContentAsString());
    for (String group : java.util.List.of("urgentNotices", "latestNews")) {
      for (JsonNode item : home.path(group)) {
        mockMvc
            .perform(get("/api/communications/public/items/{slug}", item.path("slug").asString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.structuredContent[0].text").isNotEmpty())
            .andExpect(jsonPath("$.structuredContent[1].links[0].url").isNotEmpty());
      }
    }
    mockMvc
        .perform(get("/api/communications/public/items/demo-registration-2027"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.kind").value("CAMPAIGN"));
  }

  @Test
  void publishesReviewedServiceCardsSeparatelyFromFooterLinks() throws Exception {
    String draft =
        """
        {"kind":"SERVICE_CARD","title":"Check fees","summary":"Find current fees.",
        "externalUrl":"https://www.uz.ac.zw/index.php/current-students/undergraduates/fees",
        "structuredContent":[{"type":"SERVICE_CARD","image":"student-laptop","style":"ribbon","label":"Fees","caption":""}]}
        """;
    String items = "/api/communications/editorial/items";
    String versions = "/api/communications/editorial/versions/{versionId}/";
    for (String invalid :
        java.util.List.of(
            draft.replace("www.uz.ac.zw", "outside.invalid"),
            draft.replace("student-laptop", "bad-image"),
            draft.replace("ribbon", "unknown"),
            draft.replace("Fees", "An excessively long overlay label"),
            draft.replace(
                "https://www.uz.ac.zw/index.php/current-students/undergraduates/fees", ""),
            draft.replace("SERVICE_CARD", "NEWS").replaceFirst("NEWS", "SERVICE_CARD"))) {
      mockMvc
          .perform(
              post(items).with(author()).contentType(MediaType.APPLICATION_JSON).content(invalid))
          .andExpect(status().isBadRequest());
    }
    JsonNode created =
        responseJson(
            mockMvc
                .perform(
                    post(items)
                        .with(author())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(draft))
                .andExpect(status().isOk())
                .andReturn());
    String id = created.path("versionId").asText();
    JsonNode submitted = submit(created);
    mockMvc
        .perform(get("/api/communications/public/home"))
        .andExpect(jsonPath("$.serviceCards.length()").value(4));
    mockMvc
        .perform(
            post(versions + "approve", id)
                .with(approver())
                .contentType(MediaType.APPLICATION_JSON)
                .content(expectedVersion(submitted)))
        .andExpect(status().isOk());
    JsonNode published =
        responseJson(
            mockMvc
                .perform(
                    post(versions + "publications", id)
                        .with(approver())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleNow()))
                .andExpect(status().isOk())
                .andReturn());
    mockMvc
        .perform(get("/api/communications/public/home"))
        .andExpect(jsonPath("$.serviceCards[0].title").value("Check fees"))
        .andExpect(jsonPath("$.serviceCards[0].structuredContent[0].label").value("Fees"))
        .andExpect(jsonPath("$.importantLinks.length()").value(0));
    mockMvc
        .perform(
            post(
                    "/api/communications/editorial/publications/{publicationId}/withdraw",
                    published.path("publicationId").asText())
                .with(approver())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"expectedVersion\":"
                        + published.path("publicationExpectedVersion").asLong()
                        + ",\"reason\":\"End card test\"}"))
        .andExpect(status().isOk());
    mockMvc
        .perform(get("/api/communications/public/home"))
        .andExpect(jsonPath("$.serviceCards.length()").value(4));
  }

  @Test
  void governsEventFromDraftThroughPublicReadCorrectionAndWithdrawal() throws Exception {
    JsonNode created =
        responseJson(
            mockMvc
                .perform(
                    post("/api/communications/editorial/items")
                        .with(author())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventDraft("open-day-integration")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workflowStatus").value("DRAFT"))
                .andReturn());

    String itemId = created.path("itemId").asText();
    String versionId = created.path("versionId").asText();
    long expectedVersion = created.path("expectedVersion").asLong();

    JsonNode edited =
        responseJson(
            mockMvc
                .perform(
                    put("/api/communications/editorial/versions/{versionId}", versionId)
                        .with(author())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(editEvent(expectedVersion)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("University Open Day 2026"))
                .andReturn());

    JsonNode submitted =
        responseJson(
            mockMvc
                .perform(
                    post("/api/communications/editorial/versions/{versionId}/submit", versionId)
                        .with(author())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expectedVersion(edited)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workflowStatus").value("IN_REVIEW"))
                .andReturn());

    mockMvc
        .perform(
            post("/api/communications/editorial/versions/{versionId}/approve", versionId)
                .with(authorAndApprover())
                .contentType(MediaType.APPLICATION_JSON)
                .content(expectedVersion(submitted)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.title").value("Invalid request"));

    JsonNode approved =
        responseJson(
            mockMvc
                .perform(
                    post("/api/communications/editorial/versions/{versionId}/approve", versionId)
                        .with(approver())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expectedVersion(submitted)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workflowStatus").value("APPROVED"))
                .andReturn());

    mockMvc
        .perform(
            put("/api/communications/editorial/versions/{versionId}", versionId)
                .with(author())
                .contentType(MediaType.APPLICATION_JSON)
                .content(editEvent(approved.path("expectedVersion").asLong())))
        .andExpect(status().isConflict());

    JsonNode scheduled =
        responseJson(
            mockMvc
                .perform(
                    post(
                            "/api/communications/editorial/versions/{versionId}/publications",
                            versionId)
                        .with(approver())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleNow()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publicationStatus").value("LIVE"))
                .andReturn());

    String publicationId = scheduled.path("publicationId").asText();
    long publicationVersion = scheduled.path("publicationExpectedVersion").asLong();

    mockMvc
        .perform(get("/api/communications/public/home"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.upcomingEvents[0].slug").value("open-day-integration"));
    mockMvc
        .perform(get("/api/communications/public/items/open-day-integration"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.event.timezone").value("Africa/Harare"));
    mockMvc
        .perform(get("/api/communications/public/events/open-day-integration/calendar.ics"))
        .andExpect(status().isOk())
        .andExpect(
            header()
                .string(
                    "Content-Disposition",
                    org.hamcrest.Matchers.containsString("open-day-integration.ics")))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("BEGIN:VCALENDAR")))
        .andExpect(
            content()
                .string(
                    org.hamcrest.Matchers.containsString(
                        "URL:http://localhost:3002/events/open-day-integration")))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("TZID=Africa/Harare")));

    for (int attempt = 0; attempt < 2; attempt++) {
      mockMvc
          .perform(
              put("/api/communications/publications/{publicationId}/read", publicationId)
                  .with(reader()))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.publicationId").value(publicationId));
    }

    mockMvc
        .perform(
            post("/api/communications/editorial/items/{itemId}/corrections", itemId).with(author()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.versionNumber").value(2))
        .andExpect(jsonPath("$.workflowStatus").value("DRAFT"));

    mockMvc
        .perform(
            post(
                    "/api/communications/editorial/publications/{publicationId}/withdraw",
                    publicationId)
                .with(approver())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"expectedVersion":%d,"reason":"Event cancelled"}
                    """
                        .formatted(publicationVersion)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.publicationStatus").value("WITHDRAWN"));
    mockMvc
        .perform(get("/api/communications/public/items/open-day-integration"))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                    "/api/communications/editorial/items/{itemId}", itemId)
                .with(author())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0}"))
        .andExpect(status().isConflict());
    mockMvc
        .perform(get("/api/communications/editorial/items/{itemId}/audit", itemId).with(author()))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath(
                "$.entries[*].action",
                org.hamcrest.Matchers.hasItems(
                    "Publication updated", "Article version created", "APPROVED")));
    String reinstateUrl = "/api/communications/editorial/publications/{publicationId}/reinstate";
    String restoreRequest =
        """
        {"expectedVersion":%d,"reason":"Event confirmed again"}
        """
            .formatted(publicationVersion + 1);
    mockMvc
        .perform(
            post(reinstateUrl, publicationId)
                .with(author())
                .contentType(MediaType.APPLICATION_JSON)
                .content(restoreRequest))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(
            post(reinstateUrl, publicationId)
                .with(approver())
                .contentType(MediaType.APPLICATION_JSON)
                .content(restoreRequest))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.workflowStatus").value("APPROVED"))
        .andExpect(jsonPath("$.publicationStatus").value("LIVE"))
        .andExpect(jsonPath("$.publicationId").value(publicationId))
        .andExpect(jsonPath("$.versionId").value(versionId))
        .andExpect(jsonPath("$.publicationExpectedVersion").value(publicationVersion + 2));
    mockMvc
        .perform(get("/api/communications/public/items/open-day-integration"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.title").value("University Open Day 2026"));
    assertTrue(
        workflowEvents.findAll().stream()
            .anyMatch(
                event ->
                    versionId.equals(event.getVersionId().toString())
                        && "PUBLICATION_REINSTATED".equals(event.getEventType())
                        && APPROVER_ID.equals(event.getActorUserId())
                        && "Event confirmed again".equals(event.getReason())));

    mockMvc
        .perform(
            post(reinstateUrl, publicationId)
                .with(approver())
                .contentType(MediaType.APPLICATION_JSON)
                .content(restoreRequest))
        .andExpect(status().isBadRequest());
  }

  @Test
  void supportsEditorialQueuesRejectionCategoriesMediaAndValidation() throws Exception {
    mockMvc
        .perform(get("/api/communications/editorial/items"))
        .andExpect(status().isUnauthorized());

    JsonNode category =
        responseJson(
            mockMvc
                .perform(
                    post("/api/communications/editorial/categories")
                        .with(approver())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                            """
{"code":"INTEGRATION","name":"Integration","description":"Test category","displayOrder":90,"active":true,"expectedVersion":0}
"""))
                .andExpect(status().isOk())
                .andReturn());
    mockMvc
        .perform(
            put(
                    "/api/communications/editorial/categories/{categoryId}",
                    category.path("id").asText())
                .with(approver())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
{"code":"INTEGRATION","name":"Integration notices","description":"Updated","displayOrder":91,"active":true,"expectedVersion":%d}
"""
                        .formatted(category.path("expectedVersion").asLong())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Integration notices"));

    JsonNode notice = createSimpleDraft("NOTICE", "integration-notice", null);
    JsonNode submitted = submit(notice);
    mockMvc
        .perform(
            post(
                    "/api/communications/editorial/versions/{versionId}/reject",
                    notice.path("versionId").asText())
                .with(approver())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"expectedVersion":%d,"reason":"Needs a clearer source"}
                    """
                        .formatted(submitted.path("expectedVersion").asLong())))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.workflowStatus").value("REJECTED"));

    mockMvc
        .perform(
            get("/api/communications/editorial/items")
                .queryParam("query", "integration")
                .queryParam("kind", "NOTICE")
                .queryParam("search", "integration")
                .queryParam("filter.workflowStatus", "reject")
                .queryParam("sort", "publicationStatus")
                .queryParam("direction", "desc")
                .with(author()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalItems").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
    mockMvc
        .perform(get("/api/communications/editorial/items").with(author()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totalItems").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
    mockMvc
        .perform(
            get("/api/communications/editorial/items/{itemId}", notice.path("itemId").asText())
                .with(author()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.item.slug").value("integration-notice"));
    mockMvc
        .perform(get("/api/communications/editorial/lookups/categories?size=1").with(author()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].name").exists())
        .andExpect(jsonPath("$.items[1]").doesNotExist());
    mockMvc
        .perform(get("/api/communications/editorial/categories").with(author()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].code").exists());

    mockMvc
        .perform(
            post("/api/communications/editorial/items")
                .with(author())
                .contentType(MediaType.APPLICATION_JSON)
                .content(simpleDraft("LINK", "invalid-link", null)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.title").value("Invalid request"));

    MockMultipartFile image =
        new MockMultipartFile(
            "file", "poster.png", "image/png", "image".getBytes(StandardCharsets.UTF_8));
    MockMultipartFile alternativeText =
        new MockMultipartFile(
            "alternativeText",
            "",
            "text/plain",
            "Open day poster".getBytes(StandardCharsets.UTF_8));
    JsonNode media =
        responseJson(
            mockMvc
                .perform(
                    multipart("/api/communications/editorial/media")
                        .file(image)
                        .file(alternativeText)
                        .with(author()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alternativeText").value("Open day poster"))
                .andReturn());
    mockMvc
        .perform(get("/api/communications/public/media/{assetId}", media.path("id").asText()))
        .andExpect(status().isOk())
        .andExpect(content().bytes("image".getBytes(StandardCharsets.UTF_8)));
  }

  @Test
  void generatesUniquePublicSlugsFromDraftTitles() throws Exception {
    String draftWithoutSlug =
        """
{"kind":"NEWS","title":"Café research showcase","summary":"Public research news.","structuredContent":[{"type":"PARAGRAPH","text":"Research information."}]}
""";

    mockMvc
        .perform(
            post("/api/communications/editorial/items")
                .with(author())
                .contentType(MediaType.APPLICATION_JSON)
                .content(draftWithoutSlug))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.slug").value("cafe-research-showcase"));

    mockMvc
        .perform(
            post("/api/communications/editorial/items")
                .with(author())
                .contentType(MediaType.APPLICATION_JSON)
                .content(draftWithoutSlug))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.slug").value("cafe-research-showcase-2"));
  }

  @Test
  void readsRecordHistoryAndDiscardsOnlyAnEligibleDraft() throws Exception {
    JsonNode draft = createSimpleDraft("NEWS", "compact-record-preview", null);
    String itemId = draft.path("itemId").asText();
    String record = "/api/communications/editorial/items/{itemId}";
    mockMvc.perform(get(record + "/audit", itemId)).andExpect(status().isUnauthorized());
    mockMvc
        .perform(get(record + "/audit", itemId).with(author()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.createdAt").isNotEmpty())
        .andExpect(jsonPath("$.entries[0].action").value("Article version created"));
    mockMvc
        .perform(get(record + "/audit", itemId).param("auditCursor", "1,0,0").with(author()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.entries").isEmpty());
    mockMvc
        .perform(get(record + "/audit", itemId).param("auditCursor", "1").with(author()))
        .andExpect(status().isBadRequest());
    mockMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                    record, itemId)
                .with(author())
                .contentType(MediaType.APPLICATION_JSON)
                .content(expectedVersion(draft)))
        .andExpect(status().isNoContent());
    mockMvc.perform(get(record, itemId).with(author())).andExpect(status().isNotFound());
    mockMvc
        .perform(get("/api/communications/public/items/compact-record-preview"))
        .andExpect(status().isNotFound());
  }

  private JsonNode createSimpleDraft(String kind, String slug, String externalUrl)
      throws Exception {
    return responseJson(
        mockMvc
            .perform(
                post("/api/communications/editorial/items")
                    .with(author())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(simpleDraft(kind, slug, externalUrl)))
            .andExpect(status().isOk())
            .andReturn());
  }

  private JsonNode submit(JsonNode item) throws Exception {
    return responseJson(
        mockMvc
            .perform(
                post(
                        "/api/communications/editorial/versions/{versionId}/submit",
                        item.path("versionId").asText())
                    .with(author())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(expectedVersion(item)))
            .andExpect(status().isOk())
            .andReturn());
  }

  private String eventDraft(String slug) {
    return """
{"kind":"EVENT","slug":"%s","title":"University Open Day","summary":"Meet the university community.","structuredContent":[{"type":"PARAGRAPH","text":"Applicants and families are welcome."}],"event":{"startsAt":"%s","endsAt":"%s","timezone":"Africa/Harare","attendanceMode":"IN_PERSON","venueName":"Great Hall","address":"630 Churchill Avenue","onlineUrl":null}}
"""
        .formatted(slug, eventStart, eventEnd);
  }

  private String editEvent(long expectedVersion) {
    return """
{"title":"University Open Day 2026","summary":"Meet academic teams and student services.","structuredContent":[{"type":"HEADING","text":"Plan your visit","level":2},{"type":"CALLOUT","text":"Admission is free.","tone":"INFO"}],"event":{"startsAt":"%s","endsAt":"%s","timezone":"Africa/Harare","attendanceMode":"IN_PERSON","venueName":"Great Hall","address":"630 Churchill Avenue","onlineUrl":null},"expectedVersion":%d}
"""
        .formatted(eventStart, eventEnd, expectedVersion);
  }

  private String simpleDraft(String kind, String slug, String externalUrl) {
    String external =
        externalUrl == null ? "null" : objectMapper.valueToTree(externalUrl).toString();
    return """
{"kind":"%s","slug":"%s","title":"Integration notice","summary":"A governed public notice.","structuredContent":[{"type":"PARAGRAPH","text":"Public information."}],"externalUrl":%s}
"""
        .formatted(kind, slug, external);
  }

  private String scheduleNow() {
    return """
    {"publishFrom":"%s","publishUntil":"%s","pinned":true,"featured":false,"displayOrder":1}
    """
        .formatted(Instant.now().minusSeconds(60), Instant.now().plusSeconds(86_400));
  }

  private String expectedVersion(JsonNode response) {
    return "{\"expectedVersion\":" + response.path("expectedVersion").asLong() + "}";
  }

  private JsonNode responseJson(MvcResult result) throws Exception {
    return objectMapper.readTree(result.getResponse().getContentAsByteArray());
  }

  private org.springframework.test.web.servlet.request.RequestPostProcessor author() {
    return authenticated(AUTHOR_ID, "ROLE_communications-author");
  }

  private org.springframework.test.web.servlet.request.RequestPostProcessor approver() {
    return authenticated(APPROVER_ID, "ROLE_communications-approver");
  }

  private org.springframework.test.web.servlet.request.RequestPostProcessor authorAndApprover() {
    return jwt()
        .jwt(
            token ->
                token.subject(AUTHOR_ID.toString()).claim("emhare_user_id", AUTHOR_ID.toString()))
        .authorities(withPermissions("ROLE_communications-author", "ROLE_communications-approver"));
  }

  private org.springframework.test.web.servlet.request.RequestPostProcessor reader() {
    return authenticated(READER_ID, "ROLE_student");
  }

  private org.springframework.test.web.servlet.request.RequestPostProcessor authenticated(
      UUID userId, String authority) {
    return jwt()
        .jwt(token -> token.subject(userId.toString()).claim("emhare_user_id", userId.toString()))
        .authorities(withPermissions(authority));
  }

  /**
   * ADR-0023: MockMvc's jwt() bypasses the token converter, so each role's permissions (as granted
   * to the COMMUNICATIONS_AUTHOR and COMMUNICATIONS_APPROVER roles) are added here.
   */
  private static java.util.List<org.springframework.security.core.GrantedAuthority> withPermissions(
      String... roles) {
    java.util.Set<String> authorities = new java.util.LinkedHashSet<>(java.util.List.of(roles));
    for (String role : roles) {
      if (role.equals("ROLE_communications-author")) {
        authorities.addAll(
            java.util.List.of(
                "PERM_COMMUNICATIONS_READ",
                "PERM_COMMUNICATIONS_AUTHOR",
                "PERM_COMMUNICATIONS_MEDIA_MANAGE"));
      }
      if (role.equals("ROLE_communications-approver")) {
        authorities.addAll(
            java.util.List.of(
                "PERM_COMMUNICATIONS_READ",
                "PERM_COMMUNICATIONS_APPROVE",
                "PERM_COMMUNICATIONS_PUBLISH",
                "PERM_COMMUNICATIONS_WITHDRAW",
                "PERM_COMMUNICATIONS_CATEGORY_MANAGE",
                "PERM_COMMUNICATIONS_MEDIA_MANAGE"));
      }
    }
    return authorities.stream()
        .<org.springframework.security.core.GrantedAuthority>map(SimpleGrantedAuthority::new)
        .toList();
  }
}
