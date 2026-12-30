package zw.ac.uz.emhare.notifications;

import java.util.*;
import java.util.regex.Matcher;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.notifications.api.model.ChannelSettings.Result;
import zw.ac.uz.emhare.notifications.api.model.TemplatePreview;
import zw.ac.uz.emhare.notifications.domain.model.NotificationTemplate;
import zw.ac.uz.emhare.notifications.domain.model.NotificationValues;
import zw.ac.uz.emhare.notifications.infrastructure.persistence.NotificationTemplateRepository;

/**
 * Generates examples from the saved version only. Never looks up applicants or enqueues workflow
 * events.
 *
 * @author Tinashe K
 */
@Service
public class TemplatePreviewService {
  private static final String EXAMPLE_SITE = "https://example.invalid";
  private static final String INVITATION = EXAMPLE_SITE + "/applicant/references/" + "a".repeat(43);
  private static final NotificationEmail EMAIL = new NotificationEmail(EXAMPLE_SITE);
  private static final Map<String, String> SAMPLES =
      Map.ofEntries(
          Map.entry("firstName", "Tariro"),
          Map.entry("name", "Tariro Moyo"),
          Map.entry("applicantName", "Tariro Moyo"),
          Map.entry("applicationNumber", "A2700123"),
          Map.entry("applicationTypeName", "postgraduate"),
          Map.entry("documentList", "National ID (both sides)"),
          Map.entry("decision", "verified"),
          Map.entry("intake", "August 2027"),
          Map.entry("offerNumber", "OF2700123"),
          Map.entry("programmeName", "BSc Honours in Financial Mathematics"),
          Map.entry("acceptanceDeadline", "15 February 2027 at 23:59 CAT"),
          Map.entry("paymentReference", "PAY-100145"),
          Map.entry("response", "accepted"),
          Map.entry("studentNumber", "R2700123"),
          Map.entry("refereeName", "Dr Ncube"),
          Map.entry("responseUrl", INVITATION),
          Map.entry("expiresAt", "31 January 2027 at 23:59 CAT"),
          Map.entry("requiredAction", "Confirm your module selection."),
          Map.entry("taskTitle", "Review the uploaded documents"),
          Map.entry("taskReference", "TASK-453"),
          Map.entry("dueAt", "15 February 2027 at 15:00 CAT"));

  private final NotificationTemplateRepository templates;
  private final ChannelDeliveryService channels;

  public TemplatePreviewService(
      NotificationTemplateRepository templates, ChannelDeliveryService channels) {
    this.templates = templates;
    this.channels = channels;
  }

  private static String sample(String pattern) {
    return NotificationService.TOKEN
        .matcher(pattern)
        .replaceAll(
            match ->
                Matcher.quoteReplacement(
                    SAMPLES.getOrDefault(match.group(1), "[Sample " + match.group(1) + "]")));
  }

  public TemplatePreview preview(UUID id, long expectedVersion) {
    var template =
        templates
            .findById(id)
            .orElseThrow(() -> new NoSuchElementException("Notification template was not found."));
    NotificationValues.version(template.getVersion(), expectedVersion, "Notification template");
    String subject =
        sample(Objects.requireNonNullElse(template.getSubjectTemplate(), template.getName()))
            .replaceAll("[\\r\\n]+", " ");
    String body = sample(template.getBodyTemplate());
    String html =
        EMAIL
            .render(template.getCode(), subject, body)
            .html()
            .replaceAll("href=\"[^\"]*\"", "aria-disabled=\"true\"")
            .replace(INVITATION, "[Private link disabled]");
    return new TemplatePreview(subject, body.replace(INVITATION, "[Private link disabled]"), html);
  }

  public Result send(UUID id, TemplatePreview.Send command) {
    String recipient = NotificationValues.required(command.recipient(), "Test email address");
    ChannelDeliveryService.validateEmail(recipient);
    var saved = preview(id, command.expectedVersion());
    try {
      if (!(channels.resolve(NotificationTemplate.Channel.EMAIL)
          instanceof SmtpNotificationDeliveryProvider smtp)) {
        return new Result(false, "Enable SMTP in Email and SMS defaults before sending a test.");
      }
      var delivery = smtp.sendExample(recipient, saved);
      return new Result(
          delivery.sent(),
          delivery.sent()
              ? "SMTP accepted the test email. Check the recipient inbox."
              : delivery.errorMessage());
    } catch (IllegalStateException | IllegalArgumentException failure) {
      return new Result(false, "Check the server and credentials in Email and SMS defaults.");
    }
  }
}
