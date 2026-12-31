package zw.ac.uz.emhare.notifications;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static zw.ac.uz.emhare.notifications.domain.model.NotificationChannelDefaults.*;
import static zw.ac.uz.emhare.notifications.domain.model.NotificationChannelDefaults.Channel.*;
import static zw.ac.uz.emhare.notifications.domain.model.NotificationChannelDefaults.Mode.*;

import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.notifications.api.controller.NotificationDefaultsController;
import zw.ac.uz.emhare.notifications.api.model.ChannelSettings.*;
import zw.ac.uz.emhare.notifications.domain.model.*;
import zw.ac.uz.emhare.notifications.infrastructure.persistence.NotificationChannelDefaultsRepository;

/**
 * @author Tinashe K
 */
@Testcontainers
class ChannelDeliveryTest {
  @Container
  static GenericContainer<?> mailpit =
      new GenericContainer<>("axllent/mailpit:v1.27").withExposedPorts(1025, 8025);

  @TempDir Path dir;
  NotificationChannelDefaultsRepository repository =
      mock(NotificationChannelDefaultsRepository.class);
  NotificationCredentials credentials;
  ChannelDeliveryService service;
  NotificationDefaultsController controller;
  ObjectMapper mapper = new ObjectMapper();
  Map<Channel, NotificationChannelDefaults> rows = new EnumMap<>(Channel.class);

  @BeforeEach
  void setup() throws Exception {
    credentials =
        new NotificationCredentials(Files.write(dir.resolve("key"), new byte[32]).toString());
    when(repository.findByChannel(any()))
        .thenAnswer(i -> Optional.ofNullable(rows.get((Channel) i.getArgument(0))));
    when(repository.saveAndFlush(any()))
        .thenAnswer(
            i -> {
              NotificationChannelDefaults row = i.getArgument(0);
              rows.put(row.channel(), row);
              ReflectionTestUtils.setField(row, "id", UUID.randomUUID());
              return row;
            });
    setupProvider(new DisabledNotificationDeliveryProvider());
  }

  void setupProvider(NotificationDeliveryProvider provider) {
    service =
        new ChannelDeliveryService(
            repository, credentials, provider, null, null, mapper, new NotificationEmail(""));
    controller = new NotificationDefaultsController(service);
  }

  Update email(String password) {
    return new Update(
        CUSTOM,
        "smtp.example.org",
        587,
        Security.STARTTLS,
        "mail@example.org",
        "Registry",
        "account",
        password,
        controller.read(EMAIL).version());
  }

  Update sms(String token) {
    return new Update(
        CUSTOM,
        "https://gateway.example.org/messages",
        null,
        null,
        "UZ",
        null,
        null,
        token,
        controller.read(SMS).version());
  }

  @Test
  void secretsAreBoundAndNeverReturned() throws Exception {
    assertEquals("DISABLED", controller.read(EMAIL).provider());
    assertFalse(controller.test(EMAIL, new Probe(null, -1L)).success());
    assertThrows(IllegalArgumentException.class, () -> controller.save(EMAIL, email(null)));
    var update = email("private-test-value");
    var saved = controller.save(EMAIL, update);
    assertTrue(saved.credentialStored());
    assertTrue(saved.storageReady());
    assertEquals("SMTP", saved.provider());
    assertFalse(mapper.writeValueAsString(saved).contains("private-test-value"));
    assertFalse(update.toString().contains("private-test-value"));
    var row = rows.get(EMAIL);
    String cipher = row.protectedCredential();
    assertFalse(cipher.contains("private-test-value"));
    assertThrows(IllegalStateException.class, () -> controller.save(EMAIL, update));
    controller.save(EMAIL, email(""));
    assertEquals(cipher, row.protectedCredential());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            controller.save(
                EMAIL,
                new Update(
                    CUSTOM,
                    "smtp.other.org",
                    587,
                    Security.STARTTLS,
                    "mail@example.org",
                    "Registry",
                    "account",
                    null,
                    0L)));
    assertThrows(IllegalStateException.class, () -> credentials.reveal("wrong", cipher));
    assertEquals(
        "private-test-value",
        credentials.reveal("EMAIL|smtp.example.org|587|STARTTLS|account", cipher));
    controller.save(EMAIL, email("new"));
    assertNotEquals(cipher, row.protectedCredential());
    var mail = ChannelDeliveryService.mailSender(row, "new");
    assertEquals("true", mail.getJavaMailProperties().getProperty("mail.smtp.starttls.required"));
    assertEquals("new", mail.getPassword());
    assertEquals("account", mail.getUsername());
    assertEquals(587, mail.getPort());
    assertEquals("smtp.example.org", mail.getHost());
    assertEquals("Registry", row.displayName());
    assertFalse(
        controller
            .save(EMAIL, new Update(DISABLED, null, null, null, null, null, null, null, 0L))
            .credentialStored());
    assertEquals("DISABLED", service.resolve(NotificationTemplate.Channel.EMAIL).code());
    assertThrows(
        IllegalArgumentException.class, () -> controller.test(EMAIL, new Probe("bad", 0L)));
    assertFalse(new NotificationCredentials(dir.resolve("missing").toString()).available());
    assertThrows(
        IllegalStateException.class,
        () ->
            new NotificationCredentials(dir.resolve("missing").toString())
                .protect("context", "text"));
    assertThrows(
        IllegalStateException.class,
        () -> new NotificationCredentials(Files.createFile(dir.resolve("empty")).toString()));
  }

  @Test
  void endpointAndCredentialRules() {
    for (String url :
        List.of(
            "http://gateway.test",
            "invalid url",
            "https://user@host",
            "https://",
            "https://host/?key=abc",
            "https://host/#test",
            "https://host:8181",
            "https:/path")) {
      assertThrows(
          IllegalArgumentException.class, () -> ChannelDeliveryService.validateEndpoint(SMS, url));
    }
    assertEquals("host", ChannelDeliveryService.validateEndpoint(SMS, "https://host:443/api"));
    for (String host :
        List.of(
            "127.0.0.1", "169.254.1.2", "10.0.0.1", "0.0.0.0", "ff02::1", "fc00::1", "224.0.0.1"))
      assertThrows(IllegalArgumentException.class, () -> ChannelDeliveryService.publicHost(host));
    assertThrows(IllegalStateException.class, () -> ChannelDeliveryService.publicHost("bad host"));
    ChannelDeliveryService.publicHost("8.8.8.8");
    ChannelDeliveryService.publicHost("2606:4700:4700::1111");
    assertThrows(
        IllegalArgumentException.class,
        () -> ChannelDeliveryService.validateEndpoint(EMAIL, "local"));
    for (var update :
        List.of(
            new Update(
                CUSTOM, "smtp.example.org", 25, Security.TLS, "a@b.org", "Hi", "account", "p", -1L),
            new Update(CUSTOM, "smtp.example.org", 465, null, "a@b.org", "Hi", "account", "p", -1L),
            new Update(
                CUSTOM,
                "smtp.example.org",
                465,
                Security.TLS,
                "a@b.org",
                "Hi\nTest",
                "account",
                "p",
                -1L),
            new Update(
                CUSTOM,
                "smtp.example.org",
                465,
                Security.TLS,
                "a@b.org",
                "Hi",
                "a\nccount",
                "p",
                -1L)))
      assertThrows(IllegalArgumentException.class, () -> controller.save(EMAIL, update));
    assertThrows(
        IllegalArgumentException.class, () -> controller.save(SMS, sms("token with spaces")));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            controller.save(
                SMS,
                new Update(
                    CUSTOM, "https://host", null, null, "invalid sender", null, null, "p", -1L)));
    assertEquals("SMS_HTTPS", controller.save(SMS, sms("token")).provider());
    assertEquals("UZ", controller.save(SMS, sms(null)).sender());
  }

  @Test
  void smtpConnectionAndMessageReachAnIsolatedInbox() throws Exception {
    JavaMailSenderImpl mail = new JavaMailSenderImpl();
    mail.setHost(mailpit.getHost());
    mail.setPort(mailpit.getMappedPort(1025));
    setupProvider(
        new SmtpNotificationDeliveryProvider(
            mail, null, null, "registry@example.test", "Registry", new NotificationEmail("")));
    assertEquals("DISABLED", controller.read(SMS).provider());
    assertTrue(controller.test(EMAIL, new Probe("", -1L)).success());
    assertTrue(controller.test(EMAIL, new Probe("inbox@example.test", -1L)).success());
    var inbox =
        URI.create(
            "http://" + mailpit.getHost() + ":" + mailpit.getMappedPort(8025) + "/api/v1/messages");
    try (var client = HttpClient.newHttpClient()) {
      var messages =
          client
              .send(
                  HttpRequest.newBuilder(inbox).GET().build(), HttpResponse.BodyHandlers.ofString())
              .body();
      assertTrue(messages.contains("inbox@example.test"));
      assertTrue(messages.contains("eMhare email test"));
    }
    var templates =
        mock(
            zw.ac.uz.emhare.notifications.infrastructure.persistence.NotificationTemplateRepository
                .class);
    var id = UUID.randomUUID();
    var draft =
        new NotificationTemplate(
            "OFFER_DISPATCHED_EMAIL",
            5,
            "Offer",
            "OFFER_DISPATCHED",
            NotificationTemplate.Channel.EMAIL,
            NotificationTemplate.Category.TRANSACTIONAL,
            "en-ZW",
            "Offer {{offerNumber}}",
            "Dear {{firstName}}, your offer is ready.",
            UUID.randomUUID());
    when(templates.findById(id)).thenReturn(Optional.of(draft));
    var previews = new TemplatePreviewService(templates, service);
    assertTrue(
        previews
            .send(
                id,
                new zw.ac.uz.emhare.notifications.api.model.TemplatePreview.Send(
                    "chosen@example.test", 0L))
            .success());
    try (var client = HttpClient.newHttpClient()) {
      var messages =
          mapper
              .readTree(
                  client
                      .send(
                          HttpRequest.newBuilder(inbox).GET().build(),
                          HttpResponse.BodyHandlers.ofString())
                      .body())
              .get("messages");
      var message =
          java.util.stream.StreamSupport.stream(messages.spliterator(), false)
              .filter(item -> item.get("Subject").asString().equals("[TEST] Offer OF2700123"))
              .findFirst()
              .orElseThrow();
      assertEquals(1, message.get("To").size());
      assertEquals("chosen@example.test", message.get("To").get(0).get("Address").asString());
      var details =
          mapper.readTree(
              client
                  .send(
                      HttpRequest.newBuilder(
                              inbox.resolve("message/" + message.get("ID").asString()))
                          .GET()
                          .build(),
                      HttpResponse.BodyHandlers.ofString())
                  .body());
      assertTrue(details.get("Text").asString().contains("Dear Tariro"));
      assertTrue(details.get("HTML").asString().contains("Review your offer"));
      assertFalse(details.get("HTML").asString().contains("href="));
      assertEquals(0, details.get("Attachments").size());
    }
    mail.setPort(1);
    assertFalse(controller.test(EMAIL, new Probe(null, -1L)).success());
    assertFalse(controller.test(EMAIL, new Probe("user@example.test", -1L)).success());
  }

  @Test
  void queuedOfferIgnoresLegacyAttachmentsAndOtherMailStillChecksThem() throws Exception {
    var sender = new JavaMailSenderImpl();
    sender.setHost(mailpit.getHost());
    sender.setPort(mailpit.getMappedPort(1025));
    var store = mock(software.amazon.awssdk.services.s3.S3Client.class);
    var attachments =
        mock(
            zw.ac.uz.emhare.notifications.infrastructure.persistence
                .NotificationRequestAttachmentRepository.class);
    var attachment = mock(NotificationRequestAttachment.class);
    when(attachment.getStorageUri()).thenReturn("s3://test-bucket/letter.pdf");
    when(attachment.getFileName()).thenReturn("letter.pdf");
    when(attachment.getContentType()).thenReturn("application/pdf");
    when(attachment.getSourceDocumentId()).thenReturn(UUID.randomUUID());
    var request = mock(NotificationRequest.class);
    when(request.getRecipientAddress()).thenReturn("offers@example.test");
    when(request.getBody()).thenReturn("Offer letter");
    when(request.getTemplateCode()).thenReturn("ADMISSION_OFFER_PUBLISHED_EMAIL");
    when(attachments.findAllByNotificationRequestIdOrderByAttachmentSequenceAsc(null))
        .thenReturn(List.of(attachment));
    byte[] content = "test document".getBytes();
    when(store.getObjectAsBytes(
            any(software.amazon.awssdk.services.s3.model.GetObjectRequest.class)))
        .thenReturn(
            software.amazon.awssdk.core.ResponseBytes.fromByteArray(
                software.amazon.awssdk.services.s3.model.GetObjectResponse.builder().build(),
                content));
    var provider =
        new SmtpNotificationDeliveryProvider(
            sender,
            attachments,
            store,
            "from@example.test",
            "Admissions",
            new NotificationEmail("https://portal.example.test"));
    assertEquals(0, provider.deliver(request).metadata().get("attachmentCount"));
    org.mockito.Mockito.verifyNoInteractions(attachments, store);
    when(request.getTemplateCode()).thenReturn("OTHER_EMAIL");
    assertEquals("ATTACHMENT_CHECKSUM_MISMATCH", provider.deliver(request).errorCode());
    when(attachment.getChecksumSha256())
        .thenReturn(
            HexFormat.of()
                .formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(content)));
    assertEquals(1, provider.deliver(request).metadata().get("attachmentCount"));
  }

  @Test
  void customChannelsAndTestMessagesUseTheSelectedTransport() throws Exception {
    try (var addresses = mockStatic(InetAddress.class, CALLS_REAL_METHODS)) {
      // No external calls. Resolve only the configured test names to a public address.
      var address = InetAddress.getByAddress(new byte[] {8, 8, 8, 8});
      addresses
          .when(() -> InetAddress.getAllByName("gateway.example.org"))
          .thenReturn(new InetAddress[] {address});
      addresses
          .when(() -> InetAddress.getAllByName("smtp.example.org"))
          .thenReturn(new InetAddress[] {address});
      var client = mock(HttpClient.class);
      ReflectionTestUtils.setField(service, "client", client);
      HttpResponse<String> response = mock(HttpResponse.class);
      when(response.statusCode()).thenReturn(202);
      when(response.body()).thenReturn("{\"messageId\":\"accepted-1\"}");
      when(client.<String>send(any(), any())).thenReturn(response);
      controller.save(SMS, sms("secret"));
      assertTrue(controller.test(SMS, new Probe("+263770000000", 0L)).success());
      assertFalse(controller.test(SMS, new Probe(null, 0L)).success());
      controller.save(EMAIL, email("secret"));
      assertEquals("SMTP", service.resolve(NotificationTemplate.Channel.EMAIL).code());
      assertEquals("SMS_HTTPS", service.resolve(NotificationTemplate.Channel.SMS).code());
    }
  }

  @Test
  void smsContractUsesBearerAndDoesNotReportRejectedMessagesAsSent() throws Exception {
    HttpClient client = mock(HttpClient.class);
    HttpResponse<String> response = mock(HttpResponse.class);
    when(response.statusCode()).thenReturn(200, 202, 200, 400, 429, 503, 302);
    when(response.body())
        .thenReturn(
            "{\"messageId\":\"sms-1\"}", "{\"messageId\":\"sms-2\",\"accepted\":false}", "{}");
    when(client.<String>send(any(), any()))
        .thenReturn(response)
        .thenReturn(response, response, response, response, response, response)
        .thenThrow(new java.io.IOException())
        .thenThrow(new InterruptedException());
    var gateway =
        new SmsGateway(client, mapper, URI.create("https://gateway.example.org"), "UZ", "token");
    var request = mock(NotificationRequest.class);
    UUID id = UUID.randomUUID();
    when(request.getId()).thenReturn(id);
    when(request.getBody()).thenReturn("Hello");
    when(request.getRecipientAddress()).thenReturn("+263770000000");
    assertEquals("sms-1", gateway.deliver(request).providerMessageId());
    var captured = org.mockito.ArgumentCaptor.forClass(HttpRequest.class);
    verify(client).send(captured.capture(), any());
    assertEquals(
        "Bearer token", captured.getValue().headers().firstValue("Authorization").orElseThrow());
    assertEquals(
        id.toString(), captured.getValue().headers().firstValue("Idempotency-Key").orElseThrow());
    for (boolean retry : List.of(false, false, false, true, true, false, true, true)) {
      var result = gateway.deliver(request);
      assertFalse(result.sent());
      assertEquals(retry, result.retryable());
    }
    assertTrue(Thread.interrupted());
    assertEquals("SMS_NUMBER_INVALID", gateway.send("123", "Body", id).errorCode());
  }
}
