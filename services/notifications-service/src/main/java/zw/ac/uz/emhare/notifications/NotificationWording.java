package zw.ac.uz.emhare.notifications;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/**
 * @author Tinashe K
 */
final class NotificationWording {
  private static final DateTimeFormatter HARARE =
      DateTimeFormatter.ofPattern("d MMMM uuuu 'at' HH:mm 'CAT'", Locale.UK)
          .withZone(ZoneId.of("Africa/Harare"));

  private NotificationWording() {}

  static boolean isOffer(String eventType, String templateCode) {
    return "ADMISSION_OFFER_PUBLISHED".equals(eventType)
        || "OFFER_DISPATCHED".equals(eventType)
        || "ADMISSION_OFFER_PUBLISHED_EMAIL".equals(templateCode)
        || "OFFER_DISPATCHED_EMAIL".equals(templateCode);
  }

  static String display(String key, String value) {
    return switch (key) {
      case "decision", "response" ->
          value.matches("[A-Z_]+") ? value.replace('_', ' ').toLowerCase(Locale.ROOT) : value;
      case "acceptanceDeadline", "dueAt", "expiresAt" -> {
        try {
          yield HARARE.format(Instant.parse(value));
        } catch (DateTimeParseException alreadyFormatted) {
          yield value;
        }
      }
      default -> value;
    };
  }
}
