package zw.ac.uz.emhare.studentrecords.registration.governance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.CreateWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowStatus;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;
import zw.ac.uz.emhare.studentrecords.registration.governance.infrastructure.persistence.RegistrationWindowRepository;

/**
 * @author Tinashe K
 */
class RegistrationWindowAdministrationServiceTest {
  private final RegisterReader registers = mock(RegisterReader.class);
  private static final Instant NOW = Instant.parse("2027-02-01T10:00:00Z");
  private RegistrationWindowRepository repository;
  private RegistrationWindowAdministrationService service;

  @BeforeEach
  void setUp() {
    repository = mock(RegistrationWindowRepository.class);
    service =
        new RegistrationWindowAdministrationService(
            registers, repository, Clock.fixed(NOW, ZoneOffset.UTC));
    when(repository.saveAndFlush(any(RegistrationWindow.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
  }

  @Test
  void create_shouldPersistAndExposeTheCompleteGovernedScope() {
    UUID actor = UUID.randomUUID();
    CreateWindow command = command("2027-NORMAL");

    var summary = service.create(command, actor);

    assertEquals("2027-NORMAL", summary.code());
    assertEquals(command.academicPeriodId(), summary.academicPeriodId());
    assertEquals(command.programmeId(), summary.programmeId());
    assertEquals(StudentType.REGULAR, summary.studentType());
    assertEquals(new BigDecimal("72"), summary.maximumCredits());
    assertEquals(RegistrationWindowStatus.DRAFT, summary.status());
    assertEquals(actor, summary.requestedByUserId());
    assertEquals(NOW, summary.requestedAt());
  }

  @Test
  void create_shouldRejectDuplicateCodesBeforePersisting() {
    when(repository.existsByCodeIgnoreCaseAndDeletedAtIsNull("2027-NORMAL")).thenReturn(true);

    assertEquals(
        "A registration window with this code already exists.",
        assertThrows(
                IllegalStateException.class,
                () -> service.create(command("2027-NORMAL"), UUID.randomUUID()))
            .getMessage());
  }

  @Test
  void activateAndRetire_shouldRequireCurrentVersionAndCaptureIndependentDecisions() {
    UUID requester = UUID.randomUUID();
    RegistrationWindow window = window(requester);
    when(repository.findByIdAndDeletedAtIsNull(window.getId())).thenReturn(Optional.of(window));

    var active =
        service.activate(window.getId(), 0, "Registry policy verified.", UUID.randomUUID());
    var retired =
        service.retire(window.getId(), 0, "Registration period closed.", UUID.randomUUID());

    assertEquals(RegistrationWindowStatus.ACTIVE, active.status());
    assertEquals("Registry policy verified.", active.approvalReason());
    assertEquals(RegistrationWindowStatus.RETIRED, retired.status());
    assertEquals("Registration period closed.", retired.retirementReason());
  }

  @Test
  void missingAndStaleWindows_shouldFailClosed() {
    UUID unknown = UUID.randomUUID();
    assertEquals(
        "Registration window was not found.",
        assertThrows(
                IllegalArgumentException.class,
                () -> service.activate(unknown, 0, "Approved.", UUID.randomUUID()))
            .getMessage());

    RegistrationWindow window = window(UUID.randomUUID());
    when(repository.findByIdAndDeletedAtIsNull(window.getId())).thenReturn(Optional.of(window));
    assertEquals(
        "Registration window was changed by another user. Refresh before retrying.",
        assertThrows(
                IllegalStateException.class,
                () -> service.activate(window.getId(), 1, "Approved.", UUID.randomUUID()))
            .getMessage());
  }

  @Test
  void list_shouldReturnPaginatedSummaries() {
    PageRequest page = PageRequest.of(1, 20);
    RegistrationWindow window = window(UUID.randomUUID());
    when(registers.read(
            eq(RegistrationWindow.class),
            any(),
            any(),
            any(),
            any(),
            eq(Map.of("search", "Ada")),
            eq(page)))
        .thenReturn(new PageImpl<>(List.of(window), page, 21));

    var result = service.list(page, Map.of("search", "Ada"));

    assertEquals(21, result.getTotalElements());
    assertEquals(window.getCode(), result.getContent().getFirst().code());
  }

  private static CreateWindow command(String code) {
    return new CreateWindow(
        code,
        "2027 normal registration",
        UUID.randomUUID(),
        RegistrationWindowType.NORMAL,
        NOW.minusSeconds(3600),
        NOW.plusSeconds(3600),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        StudentType.REGULAR,
        2,
        3,
        6,
        new BigDecimal("36"),
        new BigDecimal("72"),
        "{\"allowLate\":false}");
  }

  private static RegistrationWindow window(UUID requester) {
    RegistrationWindow window =
        new RegistrationWindow(
            "2027-NORMAL-" + UUID.randomUUID(),
            "2027 normal registration",
            UUID.randomUUID(),
            RegistrationWindowType.NORMAL,
            NOW.minusSeconds(3600),
            NOW.plusSeconds(3600),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            "{}",
            requester,
            NOW.minusSeconds(7200));
    ReflectionTestUtils.setField(window, "id", UUID.randomUUID());
    return window;
  }
}
