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
