package zw.ac.uz.emhare.admissions.application;

import java.util.Locale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionCycle;

/**
 * @author Tinashe K
 */
@Component
public class AdmissionsIdentifierGenerator {

  private final ApplicationNumberDefaultsService defaults;
  private final JdbcTemplate jdbcTemplate;
  private final ApplicantReferenceNumberProperties applicantReferenceNumberProperties;

  public AdmissionsIdentifierGenerator(
      JdbcTemplate jdbcTemplate,
      ApplicantReferenceNumberProperties applicantReferenceNumberProperties,
      ApplicationNumberDefaultsService defaults) {
    this.defaults = defaults;
    this.jdbcTemplate = jdbcTemplate;
    this.applicantReferenceNumberProperties = applicantReferenceNumberProperties;
  }

  public String nextApplicantNumber() {
    return applicantReferenceNumberProperties.format(
        nextSequenceValue("applicant_number_sequence"));
  }

  public String nextApplicationNumber(int intakeYear) {
    var settings = defaults.current();
    String series = settings.prefix() + String.format(Locale.ROOT, "%02d", intakeYear % 100);
    // A failed draft rolls back its allocation. Concurrent starts lock only their own series.
    long next =
        jdbcTemplate.queryForObject(
            """
            INSERT INTO application_number_counters (series, last_value) VALUES (?, 1)
            ON CONFLICT (series) DO UPDATE
            SET last_value = application_number_counters.last_value + 1
            RETURNING last_value
            """,
            Long.class,
            series);
    return series + String.format(Locale.ROOT, "%0" + settings.sequenceDigits() + "d", next);
  }

  public String nextOfferNumber(AdmissionCycle admissionCycle) {
    return nextOfferNumber(admissionCycle.getCode());
  }

  public String nextOfferNumber(String intakeCode) {
    String cycleCode =
        intakeCode
            .trim()
            .toUpperCase(Locale.ROOT)
            .replaceAll("[^A-Z0-9]+", "-")
            .replaceAll("(^-+|-+$)", "");
    return "OFR-%s-%08d".formatted(cycleCode, nextSequenceValue("offer_number_sequence"));
  }

  private long nextSequenceValue(String sequenceName) {
    Long value = jdbcTemplate.queryForObject("select nextval('" + sequenceName + "')", Long.class);
    if (value == null) {
      throw new IllegalStateException("Admissions identifier sequence did not return a value.");
    }
    return value;
  }
}
