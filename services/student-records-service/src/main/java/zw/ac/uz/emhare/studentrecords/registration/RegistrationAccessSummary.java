package zw.ac.uz.emhare.studentrecords.registration;

import java.time.Instant;
import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationType;

/** Student-facing explanation of the applicable registration timing policy. @author Tinashe K */
public record RegistrationAccessSummary(
    boolean allowed,
    RegistrationType registrationType,
    UUID registrationWindowId,
    String registrationWindowCode,
    Instant closesAt,
    UUID overrideId,
    String explanation) {}
