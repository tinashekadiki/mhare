package zw.ac.uz.emhare.studentrecords.conversion.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.UUID;

/**
 * @author Tinashe K
 */
public record StudentPhotoLinkRequest(
    @NotNull UUID photoDocumentId, @NotNull @PositiveOrZero Long expectedVersion) {}
