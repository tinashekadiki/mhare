package zw.ac.uz.emhare.common.messaging;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Immutable Admissions-to-Student-Records contract emitted only when an accepted offer has no
 * unresolved required conditions.
 *
 * @author Tinashe K
 */
public record AcceptedOfferReadyForConversionEvent(
    UUID eventId,
    int schemaVersion,
    Instant occurredAt,
    UUID applicationId,
    String applicationNumber,
    UUID offerId,
    String offerNumber,
    UUID applicantId,
    UUID applicantUserId,
    String applicantNumber,
    String applicantCategoryCode,
    String firstName,
    String lastName,
    String primaryEmail,
    UUID programmeChoiceId,
    UUID programmeId,
    UUID programmeVersionId,
    String programmeCode,
    String programmeName,
    UUID intakeId,
    LocalDate commencementDate,
    List<EntryOptionPreference> entryOptionPreferences,
    boolean previousStudyDeclared,
    String previousRegistrationNumber,
    String primaryPhone) {

  public AcceptedOfferReadyForConversionEvent(
      UUID eventId,
      int schemaVersion,
      Instant occurredAt,
      UUID applicationId,
      String applicationNumber,
      UUID offerId,
      String offerNumber,
      UUID applicantId,
      UUID applicantUserId,
      String applicantNumber,
      String applicantCategoryCode,
      String firstName,
      String lastName,
      String primaryEmail,
      UUID programmeChoiceId,
      UUID programmeId,
      UUID programmeVersionId,
      String programmeCode,
      String programmeName,
      UUID intakeId,
      LocalDate commencementDate,
      List<EntryOptionPreference> preferences) {
    this(
        eventId,
        schemaVersion,
        occurredAt,
        applicationId,
        applicationNumber,
        offerId,
        offerNumber,
        applicantId,
        applicantUserId,
        applicantNumber,
        applicantCategoryCode,
        firstName,
        lastName,
        primaryEmail,
        programmeChoiceId,
        programmeId,
        programmeVersionId,
        programmeCode,
        programmeName,
        intakeId,
        commencementDate,
        preferences,
        false,
        null,
        null);
  }

  /** From version 4 an accepted programme may have no curriculum until registration. */
  public static final int OPTIONAL_CURRICULUM_SCHEMA_VERSION = 4;

  public static final int CURRENT_SCHEMA_VERSION = OPTIONAL_CURRICULUM_SCHEMA_VERSION;
  public static final int MINIMUM_SUPPORTED_SCHEMA_VERSION = 1;

  public AcceptedOfferReadyForConversionEvent(
      UUID eventId,
      int schemaVersion,
      Instant occurredAt,
      UUID applicationId,
      String applicationNumber,
      UUID offerId,
      String offerNumber,
      UUID applicantId,
      UUID applicantUserId,
      String applicantNumber,
      String applicantCategoryCode,
      String firstName,
      String lastName,
      String primaryEmail,
      UUID programmeChoiceId,
      UUID programmeId,
      UUID programmeVersionId,
      String programmeCode,
      String programmeName,
      UUID intakeId,
      LocalDate commencementDate) {
    this(
        eventId,
        schemaVersion,
        occurredAt,
        applicationId,
        applicationNumber,
        offerId,
        offerNumber,
        applicantId,
        applicantUserId,
        applicantNumber,
        applicantCategoryCode,
        firstName,
        lastName,
        primaryEmail,
        programmeChoiceId,
        programmeId,
        programmeVersionId,
        programmeCode,
        programmeName,
        intakeId,
        commencementDate,
        List.of());
  }

  public record EntryOptionPreference(
      UUID entryOptionId, String entryOptionCode, String entryOptionName, int preferenceRank) {}
}
