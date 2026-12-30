package zw.ac.uz.emhare.notifications.api.model;

import jakarta.validation.constraints.*;

/**
 * @author Tinashe K
 */
public record TemplatePreview(String subject, String body, String html) {
  public record Send(
      @NotBlank @Email @Size(max = 254) String recipient,
      @NotNull @PositiveOrZero Long expectedVersion) {}
}
