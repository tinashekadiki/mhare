package zw.ac.uz.emhare.studentrecords.conversion;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.security.SecureRandom;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import zw.ac.uz.emhare.common.admissions.OfferRegistration;

/**
 * @author Tinashe K
 */
class StudentNumberGeneratorTest {
  private final JdbcTemplate database = mock(JdbcTemplate.class);
  private final SecureRandom random = mock(SecureRandom.class);
  private final StudentReferenceNumberProperties properties =
      new StudentReferenceNumberProperties();
  private final StudentNumberGenerator generator =
      new StudentNumberGenerator(database, properties, random);
  private final OfferRegistration.Request request =
      new OfferRegistration.Request(UUID.randomUUID(), UUID.randomUUID(), "LOCAL", 2026, false);

  @Test
  void drawsDigitsAndLetterIndependentlyOfCounterAndRedrawsCollisions() {
    when(database.queryForObject(anyString(), eq(Long.class), eq("R"), eq(2026))).thenReturn(42L);
    when(random.nextLong(180_000L)).thenReturn(179_999L, 10_007L);
    when(database.queryForList(
            anyString(),
            eq(String.class),
            (Object) argThat((String[] batch) -> batch.length == 1 && batch[0].equals("R260007C"))))
        .thenReturn(List.of("R260007C"));
    assertEquals("R260007C", generator.newReservation(request).getStudentNumber());
    verify(database)
        .queryForList(
            anyString(),
            eq(String.class),
            (Object) argThat((String[] batch) -> batch.length == 1 && batch[0].equals("R269999Y")));
    verify(random, times(2)).nextLong(180_000L);
  }

  @Test
  void checksTheEntireRangeBeforeDeclaringExhaustion() {
    when(database.queryForObject(anyString(), eq(Long.class), eq("R"), eq(2026))).thenReturn(999L);
    properties.setSerialDigits(3);
    properties.setCheckLetters("A");
    when(random.nextLong(1_000L)).thenReturn(998L);
    assertThrows(IllegalStateException.class, () -> generator.newReservation(request));
    verify(database)
        .queryForList(
            anyString(),
            eq(String.class),
            (Object)
                argThat(
                    (String[] batch) ->
                        batch.length == 512
                            && batch[0].equals("R26998A")
                            && batch[511].equals("R26509A")));
    verify(database)
        .queryForList(
            anyString(),
            eq(String.class),
            (Object)
                argThat(
                    (String[] batch) ->
                        batch.length == 488
                            && batch[0].equals("R26510A")
                            && batch[487].equals("R26997A")));
  }

  @Test
  void rejectsACounterAllocationThatReturnsNoValue() {
    assertThrows(IllegalStateException.class, () -> generator.newReservation(request));
  }
}
