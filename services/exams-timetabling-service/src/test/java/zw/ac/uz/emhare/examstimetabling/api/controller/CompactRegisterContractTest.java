package zw.ac.uz.emhare.examstimetabling.api.controller;

import static org.mockito.Mockito.mock;

import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.examstimetabling.invigilation.domain.model.ExamAttendanceRecord;
import zw.ac.uz.emhare.examstimetabling.invigilation.domain.model.ExamAttendanceSession;
import zw.ac.uz.emhare.examstimetabling.invigilation.domain.model.ExamIncidentReport;
import zw.ac.uz.emhare.examstimetabling.setup.domain.model.ExamSession;
import zw.ac.uz.emhare.examstimetabling.setup.domain.model.ExamSessionSlot;
import zw.ac.uz.emhare.examstimetabling.setup.domain.model.ExamVenue;
import zw.ac.uz.emhare.examstimetabling.setup.domain.model.ExamVenueAvailabilityWindow;
import zw.ac.uz.emhare.examstimetabling.setup.domain.model.ExamVenueType;
import zw.ac.uz.emhare.examstimetabling.setup.domain.model.ModuleExamRequirement;
import zw.ac.uz.emhare.examstimetabling.timetable.domain.model.ExamMasterTimetableEntry;
import zw.ac.uz.emhare.examstimetabling.timetable.domain.model.ExamTimetableGenerationRun;
import zw.ac.uz.emhare.examstimetabling.timetable.domain.model.ExamTimetableVenueAllocation;
import zw.ac.uz.emhare.testsupport.registers.CompactRegisterContract;

/**
 * @author Tinashe K
 */
class CompactRegisterContractTest {
  @Test
  void routesKnownRegisterRecordsToTheirServiceProjection() throws Exception {
    EntityManager manager = mock(EntityManager.class);
    CompactRegisterContract.verify(
        new CompactRegisterController(manager),
        manager,
        "/api/exams/compact-records",
        Map.ofEntries(
            Map.entry("exam-venue-types", ExamVenueType.class),
            Map.entry("exam-sessions", ExamSession.class),
            Map.entry("exam-session-slots", ExamSessionSlot.class),
            Map.entry("exam-venues", ExamVenue.class),
            Map.entry("exam-venue-availability", ExamVenueAvailabilityWindow.class),
            Map.entry("module-exam-requirements", ModuleExamRequirement.class),
            Map.entry("exam-timetable-runs", ExamTimetableGenerationRun.class),
            Map.entry("exam-timetable-entries", ExamMasterTimetableEntry.class),
            Map.entry("exam-timetable-venue-allocations", ExamTimetableVenueAllocation.class),
            Map.entry("exam-attendance-sessions", ExamAttendanceSession.class),
            Map.entry("exam-attendance-records", ExamAttendanceRecord.class),
            Map.entry("exam-incidents", ExamIncidentReport.class)));
  }
}
