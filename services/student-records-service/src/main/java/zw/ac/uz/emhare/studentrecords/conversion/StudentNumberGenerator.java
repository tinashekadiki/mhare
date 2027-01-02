package zw.ac.uz.emhare.studentrecords.conversion;

import java.security.SecureRandom;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.admissions.OfferRegistration;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentNumberReservation;

/**
 * @author Tinashe K
 */
@Component
public class StudentNumberGenerator {
  private static final int RANDOM_ATTEMPTS = 16;
  private static final int SEARCH_BATCH_SIZE = 512;
  private static final String ALLOCATE_SEQUENCE_SQL =
      """
            INSERT INTO student_number_counters (number_prefix, cohort_year, next_value)
            VALUES (?, ?, 1)
            ON CONFLICT (number_prefix, cohort_year)
            DO UPDATE SET next_value = student_number_counters.next_value + 1
            RETURNING next_value - 1
            """;

  // Include historical and soft-deleted records. An issued number is never recycled.
  private static final String AVAILABLE_NUMBER_SQL =
      """
      SELECT candidate FROM unnest(?::varchar[]) AS choices(candidate)
      WHERE NOT EXISTS (SELECT 1 FROM student_number_reservations WHERE student_number = candidate)
        AND NOT EXISTS (SELECT 1 FROM students WHERE student_number = candidate)
      LIMIT 1
      """;

  private final JdbcTemplate database;
  private final StudentReferenceNumberProperties properties;
  private final SecureRandom random;

  @Autowired
  public StudentNumberGenerator(
      JdbcTemplate database, StudentReferenceNumberProperties properties) {
    this(database, properties, new SecureRandom());
  }

  StudentNumberGenerator(
      JdbcTemplate database, StudentReferenceNumberProperties properties, SecureRandom random) {
    this.database = database;
    this.properties = properties;
    this.random = random;
  }

  // The counter row stays locked until the caller persists the reservation and commits.
  @Transactional(propagation = Propagation.MANDATORY)
  public StudentNumberReservation newReservation(OfferRegistration.Request request) {
    String prefix = properties.prefixFor(request.applicantCategoryCode());
    int year = request.cohortYear();
    Long sequence = database.queryForObject(ALLOCATE_SEQUENCE_SQL, Long.class, prefix, year);
    if (sequence == null) {
      throw new IllegalStateException("Student number counter did not return an allocation.");
    }
    return new StudentNumberReservation(
        request.userId(), request.offerId(), availableNumber(prefix, year), prefix, year, sequence);
  }

  private String availableNumber(String prefix, int year) {
    long capacity = properties.capacity();
    for (int attempt = 0; attempt < RANDOM_ATTEMPTS; attempt++) {
      String candidate = properties.format(prefix, year, random.nextLong(capacity));
      var available = availableNumbers(new String[] {candidate});
      if (!available.isEmpty()) return available.getFirst();
    }

    // Near exhaustion, check every remaining possibility in bounded batches from a random start.
    long start = random.nextLong(capacity);
    for (long offset = 0; offset < capacity; offset += SEARCH_BATCH_SIZE) {
      String[] batch = new String[(int) Math.min(SEARCH_BATCH_SIZE, capacity - offset)];
      for (int index = 0; index < batch.length; index++) {
        batch[index] = properties.format(prefix, year, (start + offset + index) % capacity);
      }
      var available = availableNumbers(batch);
      if (!available.isEmpty()) return available.getFirst();
    }
    throw new IllegalStateException(
        "Student number capacity is exhausted for " + prefix + year + ".");
  }

  private List<String> availableNumbers(String[] candidates) {
    return database.queryForList(AVAILABLE_NUMBER_SQL, String.class, (Object) candidates);
  }
}
