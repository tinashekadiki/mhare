package zw.ac.uz.emhare.studentrecords.registration.governance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationType;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowContext;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowStatus;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;
import zw.ac.uz.emhare.studentrecords.registration.governance.infrastructure.persistence.RegistrationWindowRepository;

/**
 * @author Tinashe K
 */
class RegistrationWindowPolicyServiceTest {
  private static final Instant NOW = Instant.parse("2026-08-30T10:00:00Z");
  private final UUID periodId = UUID.randomUUID();
  private RegistrationWindowRepository repository;
  private RegistrationWindowPolicyService service;
  private RegistrationWindowContext context;

  @BeforeEach
  void setUp() {
    repository = mock(RegistrationWindowRepository.class);
    service = new RegistrationWindowPolicyService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    context =
        new RegistrationWindowContext(
            periodId,
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            StudentType.REGULAR,
            2);
  }

  @Test
  void selectsTheMostSpecificOpenWindow() {
    RegistrationWindow institution = activeWindow(null, null, null, null, null);
    RegistrationWindow programme = activeWindow(null, null, context.programmeId(), null, null);
    when(repository
            .findAllByAcademicPeriodIdAndWindowTypeAndStatusAndDeletedAtIsNullOrderByOpensAtAsc(
                periodId, RegistrationWindowType.NORMAL, RegistrationWindowStatus.ACTIVE))
        .thenReturn(List.of(institution, programme));

    assertEquals(
        programme.getId(),
        service.resolve(context, RegistrationType.NORMAL).orElseThrow().window().getId());
  }

  @Test
  void failsClosedWhenEquallySpecificMatchingWindowsOverlap() {
    RegistrationWindow first = activeWindow(null, null, context.programmeId(), null, null);
    RegistrationWindow second = activeWindow(null, null, context.programmeId(), null, null);
    when(repository
            .findAllByAcademicPeriodIdAndWindowTypeAndStatusAndDeletedAtIsNullOrderByOpensAtAsc(
                periodId, RegistrationWindowType.NORMAL, RegistrationWindowStatus.ACTIVE))
        .thenReturn(List.of(first, second));

    assertThrows(
        IllegalStateException.class, () -> service.resolve(context, RegistrationType.NORMAL));
  }

  @Test
  void fallsForwardToLateOnlyWhenCreatingANormalRegistration() {
    RegistrationWindow late =
        activeWindow(null, null, null, null, null, RegistrationWindowType.LATE);
    when(repository
            .findAllByAcademicPeriodIdAndWindowTypeAndStatusAndDeletedAtIsNullOrderByOpensAtAsc(
                periodId, RegistrationWindowType.NORMAL, RegistrationWindowStatus.ACTIVE))
        .thenReturn(List.of());
    when(repository
            .findAllByAcademicPeriodIdAndWindowTypeAndStatusAndDeletedAtIsNullOrderByOpensAtAsc(
                periodId, RegistrationWindowType.LATE, RegistrationWindowStatus.ACTIVE))
        .thenReturn(List.of(late));

    assertEquals(true, service.resolve(context, RegistrationType.NORMAL).orElseThrow().late());
    assertEquals(true, service.resolveExact(context, RegistrationType.NORMAL).isEmpty());
  }

  private RegistrationWindow activeWindow(
      UUID level, UUID unit, UUID programme, StudentType studentType, Integer stage) {
    return activeWindow(level, unit, programme, studentType, stage, RegistrationWindowType.NORMAL);
  }

  private RegistrationWindow activeWindow(
      UUID level,
      UUID unit,
      UUID programme,
      StudentType studentType,
      Integer stage,
      RegistrationWindowType type) {
    RegistrationWindow window =
        new RegistrationWindow(
            "WINDOW-" + UUID.randomUUID(),
            "Registration",
            periodId,
            type,
            NOW.minusSeconds(3600),
            NOW.plusSeconds(3600),
            level,
            unit,
            programme,
            studentType,
            stage,
            null,
            null,
            null,
            null,
            "{}",
            UUID.randomUUID(),
            NOW.minusSeconds(7200));
    window.activate(UUID.randomUUID(), "Policy approved.", NOW.minusSeconds(4000));
    ReflectionTestUtils.setField(window, "id", UUID.randomUUID());
    return window;
  }
}
