package zw.ac.uz.emhare.admissions.api.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * @author Tinashe K
 */
public record RetireApplicationTypeRequest(
    @NotNull Action action, @NotNull @Min(0) Long expectedVersion) {
  public enum Action {
    DELETE,
    ARCHIVE
  }
}
