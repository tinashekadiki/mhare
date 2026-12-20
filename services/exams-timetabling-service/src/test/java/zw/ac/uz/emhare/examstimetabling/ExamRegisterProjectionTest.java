package zw.ac.uz.emhare.examstimetabling;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.*;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.examstimetabling.invigilation.*;
import zw.ac.uz.emhare.examstimetabling.invigilation.api.model.ExamInvigilationApiModels.*;
import zw.ac.uz.emhare.examstimetabling.invigilation.domain.model.*;
import zw.ac.uz.emhare.examstimetabling.setup.*;
import zw.ac.uz.emhare.examstimetabling.setup.api.model.ExamSetupApiModels.*;
import zw.ac.uz.emhare.examstimetabling.setup.domain.model.*;
import zw.ac.uz.emhare.examstimetabling.timetable.domain.model.*;

/** Exercises row mapping separately from the database criteria checks. @author Tinashe K */
@SuppressWarnings("unchecked")
class ExamRegisterProjectionTest {
  private final EntityManager manager = mock(EntityManager.class);

  private <T> void select(Class<T> type, List<T> rows) {
    TypedQuery<Long> count = mock(TypedQuery.class);
    when(manager.createQuery(anyString(), eq(Long.class))).thenReturn(count);
    when(count.getSingleResult()).thenReturn((long) rows.size());
    TypedQuery<T> page = mock(TypedQuery.class);
    when(manager.createQuery(anyString(), eq(type))).thenReturn(page);
    when(page.getResultList()).thenReturn(rows);
  }

  @Test
  void sessionAndVenueListsExcludeDetailsUntilScopedToAParent() {
    var register = new ExamSetupRegister(manager, mock(ExamSetupService.class));
    var venue = mock(ExamVenue.class, RETURNS_DEEP_STUBS);
    var session = mock(ExamSession.class);
    var window = mock(ExamVenueAvailabilityWindow.class);
    when(venue.getCode()).thenReturn("GH");
    when(session.getCode()).thenReturn("TEST");
    when(window.getNotes()).thenReturn("Available");
    select(ExamVenue.class, List.of(venue));
    select(ExamSession.class, List.of(session));
    select(ExamVenueAvailabilityWindow.class, List.of(window));
    var venues = register.page("venues", Map.of(), false);
    assertThat(((VenueSummary) venues.items().getFirst()).code()).isEqualTo("GH");
    var sessions = register.page("sessions", Map.of(), false);
    assertThat(((SessionSummary) sessions.items().getFirst()).code()).isEqualTo("TEST");
    assertThatIllegalArgumentException()
        .isThrownBy(() -> register.page("availability", Map.of(), false));
    var availability =
        register.page("availability", Map.of("parentId", UUID.randomUUID().toString()), false);
    assertThat(((AvailabilitySummary) availability.items().getFirst()).notes())
        .isEqualTo("Available");
  }

  @Test
  void openAndUnopenedRoomsReturnAttendanceTotalsWithoutStudentDetails() {
    var register = new InvigilationRegister(manager, mock(GovernedExamInvigilationService.class));
    assertThatIllegalArgumentException().isThrownBy(() -> register.attendance(Map.of(), false));
    var first = mock(ExamTimetableVenueAllocation.class, RETURNS_DEEP_STUBS);
    var second = mock(ExamTimetableVenueAllocation.class, RETURNS_DEEP_STUBS);
    var session = mock(ExamAttendanceSession.class);
    select(ExamTimetableVenueAllocation.class, List.of(first, second));
    TypedQuery<ExamAttendanceSession> sessions = mock(TypedQuery.class, RETURNS_SELF);
    when(manager.createQuery(anyString(), eq(ExamAttendanceSession.class))).thenReturn(sessions);
    when(sessions.getSingleResultOrNull()).thenReturn(null, session);
    TypedQuery<Object[]> totals = mock(TypedQuery.class, RETURNS_SELF);
    when(manager.createQuery(anyString(), eq(Object[].class))).thenReturn(totals);
    when(totals.getSingleResult()).thenReturn(new Object[] {2L, 1L, 1L, 5L, 0L});
    when(totals.getResultList())
        .thenReturn(
            List.of(
                new Object[] {ExamAttendanceRecord.Status.PRESENT, 2L},
                new Object[] {ExamAttendanceRecord.Status.EXPECTED, 5L}));
    var rooms = register.rooms(Map.of());
    assertThat(rooms.totalElements()).isEqualTo(2);
    assertThat(((VenueOperationSummary) rooms.items().getFirst()).attendanceSession()).isNull();
    var active = ((VenueOperationSummary) rooms.items().getLast()).attendanceSession();
    assertThat(active.presentCandidateCount()).isEqualTo(2);
    assertThat(active.outstandingCandidateCount()).isEqualTo(5);
    assertThat(active.attendanceRecords()).isEmpty();
    assertThat(active.incidents()).isEmpty();
  }
}
