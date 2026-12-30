package zw.ac.uz.emhare.notifications.api.model;

import jakarta.validation.constraints.*;
import zw.ac.uz.emhare.notifications.domain.model.NotificationChannelDefaults.*;

/**
 * @author Tinashe K
 */
public final class ChannelSettings {
  private ChannelSettings() {}

  public record Update(
      @NotNull Mode mode,
      @Size(max = 500) String endpoint,
      Integer port,
      Security security,
      @Size(max = 254) String sender,
      @Size(max = 120) String displayName,
      @Size(max = 254) String username,
      @Size(max = 2048) String credential,
      @NotNull Long expectedVersion) {
    @Override
    public String toString() {
      return "Notification channel update [redacted]";
    }
  }

  public record Summary(
      Channel channel,
      Mode mode,
      String endpoint,
      Integer port,
      Security security,
      String sender,
      String displayName,
      String username,
      boolean credentialStored,
      boolean storageReady,
      String provider,
      long version) {}

  public record Probe(@Size(max = 254) String recipient, @NotNull Long expectedVersion) {}

  public record Result(boolean success, String message) {}
}
