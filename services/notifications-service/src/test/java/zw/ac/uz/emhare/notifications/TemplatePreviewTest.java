package zw.ac.uz.emhare.notifications;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import zw.ac.uz.emhare.notifications.api.controller.TemplatePreviewController;
import zw.ac.uz.emhare.notifications.api.model.TemplatePreview.*;
import zw.ac.uz.emhare.notifications.domain.model.NotificationTemplate;
import zw.ac.uz.emhare.notifications.infrastructure.persistence.NotificationTemplateRepository;

/**
 * @author Tinashe K
 */
class TemplatePreviewTest {
  final NotificationTemplateRepository repository = mock(NotificationTemplateRepository.class);
  final ChannelDeliveryService channels = mock(ChannelDeliveryService.class);
  final UUID id = UUID.randomUUID();
  final TemplatePreviewService examples = new TemplatePreviewService(repository, channels);
  final TemplatePreviewController controller = new TemplatePreviewController(examples);

  @BeforeEach
  void setup() {
    example(
        "ADMISSION_OFFER_PUBLISHED_EMAIL",
        "Offer {{offerNumber}}",
        "Dear {{applicantName}}, {{programmeName}} <script>bad</script> {{custom.value}}");
  }

  void example(String code, String subject, String body) {
    var template =
        new NotificationTemplate(
            code,
            4,
            "Sample template",
            "EXAMPLE",
            NotificationTemplate.Channel.EMAIL,
            NotificationTemplate.Category.TRANSACTIONAL,
            "en-ZW",
            subject,
            body,
            UUID.randomUUID());
    when(repository.findById(id)).thenReturn(Optional.of(template));
  }

  @Test
  void previewIsEscapedAndDoesNotAccessTheProvider() {
    var result = controller.preview(id, 0);
    assertTrue(result.subject().contains("OF"));
    assertTrue(result.html().contains("cid:uz-crest"));
    assertTrue(result.html().contains("Review your offer"));
    assertFalse(result.html().contains("href="));
    assertTrue(result.html().contains("&lt;script&gt;"));
    assertTrue(result.body().contains("Tariro"));
    assertFalse(result.body().contains("{{"));
    verifyNoInteractions(channels);
  }

  @Test
  void neverResolvesRealInvitationLinksAndUsesAFallbackSubject() {
    example("REFEREE_REFERENCE_REQUEST_EMAIL", null, "Dear {{refereeName}},\n\n{{responseUrl}}");
    var result = controller.preview(id, 0);
    assertEquals("Sample template", result.subject());
    assertTrue(result.html().contains("Submit your reference"));
    assertFalse(result.html().contains("href="));
    assertFalse(result.body().contains("https://"));
  }

  @Test
  void invalidOrChangedVersionsAndMultipleRecipientsAreBlocked() {
    assertThrows(NoSuchElementException.class, () -> controller.preview(UUID.randomUUID(), 0));
    assertThrows(
        IllegalStateException.class, () -> controller.send(id, new Send("a@example.test", 1L)));
    for (String invalid :
        List.of(
            "", "a@example.test,b@example.test", "bad", "a@example.test\r\nBcc:other@example.test"))
      assertThrows(
          IllegalArgumentException.class, () -> controller.send(id, new Send(invalid, 0L)));
    verifyNoInteractions(channels);
  }

  @Test
  void onlyConfiguredSmtpMayDeliver() {
    when(channels.resolve(NotificationTemplate.Channel.EMAIL))
        .thenReturn(new DisabledNotificationDeliveryProvider());
    assertFalse(controller.send(id, new Send("a@example.test", 0L)).success());
    when(channels.resolve(NotificationTemplate.Channel.EMAIL))
        .thenThrow(new IllegalStateException("private details"));
    assertFalse(
        controller.send(id, new Send("a@example.test", 0L)).message().contains("private details"));
  }

  @Test
  void validatesTheRestContractAndNeverAcceptsArbitraryMailContent() throws Exception {
    var smtp = mock(SmtpNotificationDeliveryProvider.class);
    when(channels.resolve(NotificationTemplate.Channel.EMAIL)).thenReturn(smtp);
    var example = controller.preview(id, 0);
    when(smtp.sendExample("a@example.test", example))
        .thenReturn(
            NotificationDeliveryProvider.DeliveryResult.sent("ok", Map.of()),
            NotificationDeliveryProvider.DeliveryResult.failed(true, "SMTP", "Not sent", Map.of()));
    var mvc = MockMvcBuilders.standaloneSetup(controller).build();
    var path = "/api/notifications/templates/" + id;
    mvc.perform(get(path + "/preview?expectedVersion=0"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.subject").value(example.subject()));
    mvc.perform(
            post(path + "/test-email")
                .contentType("application/json")
                .content("{\"recipient\":\"a@example.test,b@example.test\",\"expectedVersion\":0}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post(path + "/test-email")
                .contentType("application/json")
                .content("{\"recipient\":\"a@example.test\",\"expectedVersion\":0}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true));
    verify(smtp).sendExample("a@example.test", example);
    assertFalse(controller.send(id, new Send("a@example.test", 0L)).success());
  }
}
