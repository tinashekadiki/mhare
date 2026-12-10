package zw.ac.uz.emhare.common.messaging;

import static org.assertj.core.api.Assertions.*;

import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import zw.ac.uz.emhare.common.admissions.*;

/** Rejects incomplete financial evidence at the service boundary. @author Tinashe K */
class AdmissionFeeAndCalendarContractsTest {
  private final UUID id = UUID.randomUUID();
  private final Instant now = Instant.now();

  private ApplicationFeeReceiptRequested receipt(String invalid) {
    return new ApplicationFeeReceiptRequested(
        invalid.equals("eventId") ? null : id,
        invalid.equals("version") ? 2 : 1,
        invalid.equals("occurredAt") ? null : now,
        invalid.equals("receiptId") ? null : id,
        invalid.equals("owner") ? null : id,
        switch (invalid) {
          case "receiptNumber" -> null;
          case "invalidNumber" -> "../example";
          default -> "REC-01";
        },
        switch (invalid) {
          case "reference" -> null;
          case "blankReference" -> " ";
          default -> "PAY-01";
        },
        switch (invalid) {
          case "provider" -> null;
          case "blankProvider" -> "";
          default -> "ECOCASH";
        },
        switch (invalid) {
          case "transaction" -> null;
          case "blankTransaction" -> " ";
          default -> "E001";
        },
        switch (invalid) {
          case "amount" -> null;
          case "zero" -> BigDecimal.ZERO;
          case "negative" -> BigDecimal.ONE.negate();
          default -> BigDecimal.TEN;
        },
        switch (invalid) {
          case "currency" -> null;
          case "invalidCurrency" -> "usd";
          default -> "USD";
        },
        invalid.equals("paidAt") ? null : now);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "eventId",
        "version",
        "occurredAt",
        "receiptId",
        "owner",
        "receiptNumber",
        "invalidNumber",
        "reference",
        "blankReference",
        "provider",
        "blankProvider",
        "transaction",
        "blankTransaction",
        "amount",
        "zero",
        "negative",
        "currency",
        "invalidCurrency",
        "paidAt"
      })
  void rejectsInvalidReceiptEvidence(String invalid) {
    assertThatThrownBy(() -> receipt(invalid)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void keepsTheOriginalPaidAmountAndReceiptIdentity() {
    var valid = receipt("");
    assertThat(valid.amount()).isEqualByComparingTo(BigDecimal.TEN);
    assertThat(valid.currency()).isEqualTo("USD");
    var stored = new ApplicationFeeReceiptStored(id, 1, id, valid.receiptNumber(), id, now);
    assertThat(stored.receiptNumber()).isEqualTo(valid.receiptNumber());
  }

  @ParameterizedTest
  @ValueSource(strings = {"event", "version", "receipt", "number", "blank", "document", "storedAt"})
  void rejectsStorageAcknowledgementWithMissingEvidence(String invalid) {
    assertThatThrownBy(
            () ->
                new ApplicationFeeReceiptStored(
                    invalid.equals("event") ? null : id,
                    invalid.equals("version") ? 0 : 1,
                    invalid.equals("receipt") ? null : id,
                    invalid.equals("number") ? null : invalid.equals("blank") ? " " : "REC",
                    invalid.equals("document") ? null : id,
                    invalid.equals("storedAt") ? null : now))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void resolvesEveryCombinationOfProgrammeAndIntakeCalendarDates() {
    LocalDate day = LocalDate.of(2027, 8, 1);
    for (int fields = 0; fields < 8; fields++) {
      var registration = (fields & 1) != 0 ? day : null;
      var orientation = (fields & 2) != 0 ? day.plusDays(1) : null;
      var commencement = (fields & 4) != 0 ? day.plusDays(4) : null;
      var dates = new ProgrammeOfferDates(id, registration, orientation, commencement, 1L);
      var inherited = dates.resolve(day.minusDays(1), day.plusDays(2), day.plusDays(5));
      assertThat(inherited.registrationDate())
          .isEqualTo(registration == null ? day.minusDays(1) : registration);
      assertThat(inherited.orientationDate())
          .isEqualTo(orientation == null ? day.plusDays(2) : orientation);
      assertThat(inherited.commencementDate())
          .isEqualTo(commencement == null ? day.plusDays(5) : commencement);
      assertThat(dates.inheritsEveryDate()).isEqualTo(fields == 0);
    }
    assertThat(new ProgrammeOfferDates.Dates(null, null, null).commencementDate()).isNull();
    assertThat(new ProgrammeOfferDates.Dates(null, null, day).registrationDate()).isNull();
    assertThatThrownBy(() -> new ProgrammeOfferDates.Dates(day.plusDays(1), null, day))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new ProgrammeOfferDates.Dates(null, day.plusDays(1), day))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void anExternalAcknowledgementMustHaveARecordForAnAppliedAdjustment() {
    for (var action : java.util.Arrays.asList(null, "", " ")) {
      assertThatThrownBy(() -> new AdmissionCorrectionEvidence(id, id, id, action, null, now))
          .isInstanceOf(IllegalArgumentException.class);
    }
    assertThatThrownBy(() -> new AdmissionCorrectionEvidence(id, id, id, "NO_CHANGE", id, now))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new AdmissionCorrectionEvidence(id, id, id, "CREDIT_NOTE", null, now))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(
            new AdmissionCorrectionEvidence(id, id, id, "CREDIT_NOTE", id, now)
                .verified(id)
                .recordId())
        .isEqualTo(id);
    assertThat(
            new AdmissionCorrectionEvidence(id, id, id, "NO_CHANGE", null, now)
                .verified(id)
                .recordId())
        .isNull();
  }
}
