package zw.ac.uz.emhare.examstimetabling.api.controller;

import static zw.ac.uz.emhare.common.persistence.CompactRecord.field;

import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.persistence.CompactRecord;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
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

/** Details and recorded revisions for the service's administrative registers. @author Tinashe K */
@RestController
@Transactional(readOnly = true)
@RequestMapping("/api/exams/compact-records")
public class CompactRegisterController {
  private static final Map<String, CompactRecord> RECORDS =
      Map.ofEntries(
          Map.entry(
              "exam-venue-types",
              CompactRecord.of(
                  ExamVenueType.class,
                  "Exam venue type",
                  field("Name", ExamVenueType::getName),
                  field("Code", ExamVenueType::getCode),
                  field("Description", ExamVenueType::getDescription),
                  field("Active", ExamVenueType::isActive))),
          Map.entry(
              "exam-sessions",
              CompactRecord.of(
                  ExamSession.class,
                  "Exam session",
                  field("Name", ExamSession::getName),
                  field("Code", ExamSession::getCode),
                  field("Status", ExamSession::getStatus),
                  field("Academic period code", ExamSession::getAcademicPeriodCode),
                  field("Assessment type", ExamSession::getAssessmentType),
                  field("Starts on", ExamSession::getStartsOn),
                  field("Ends on", ExamSession::getEndsOn),
                  field("Approved at", ExamSession::getApprovedAt))),
          Map.entry(
              "exam-session-slots",
              CompactRecord.of(
                  ExamSessionSlot.class,
                  "Exam session slot",
                  field("Code", ExamSessionSlot::getCode),
                  field("Starts at", ExamSessionSlot::getStartsAt),
                  field("Ends at", ExamSessionSlot::getEndsAt))),
          Map.entry(
              "exam-venues",
              CompactRecord.of(
                  ExamVenue.class,
                  "Exam venue",
                  field("Name", ExamVenue::getName),
                  field("Code", ExamVenue::getCode),
                  field("Campus name", ExamVenue::getCampusName),
                  field("Building name", ExamVenue::getBuildingName),
                  field("Room name", ExamVenue::getRoomName),
                  field("Examination capacity", ExamVenue::getExaminationCapacity),
                  field("Active", ExamVenue::isActive))),
          Map.entry(
              "exam-venue-availability",
              CompactRecord.of(
                  ExamVenueAvailabilityWindow.class,
                  "Exam venue availability",
                  field("Available from", ExamVenueAvailabilityWindow::getAvailableFrom),
                  field("Available until", ExamVenueAvailabilityWindow::getAvailableUntil))),
          Map.entry(
              "module-exam-requirements",
              CompactRecord.of(
                  ModuleExamRequirement.class,
                  "Module exam requirement",
                  field("Module name", ModuleExamRequirement::getModuleName),
                  field("Module code", ModuleExamRequirement::getModuleCode),
                  field("Status", ModuleExamRequirement::getStatus),
                  field("Requirement version", ModuleExamRequirement::getRequirementVersion),
                  field("Duration minutes", ModuleExamRequirement::getDurationMinutes),
                  field("Reading time minutes", ModuleExamRequirement::getReadingTimeMinutes),
                  field("Special requirements", ModuleExamRequirement::getSpecialRequirements))),
          Map.entry(
              "exam-timetable-runs",
              CompactRecord.of(
                  ExamTimetableGenerationRun.class,
                  "Timetable run",
                  field("Status", ExamTimetableGenerationRun::getStatus),
                  field("Run number", ExamTimetableGenerationRun::getRunNumber),
                  field("Candidate count", ExamTimetableGenerationRun::getCandidateCount),
                  field("Module count", ExamTimetableGenerationRun::getModuleCount),
                  field(
                      "Timetable entry count", ExamTimetableGenerationRun::getTimetableEntryCount),
                  field("Conflict count", ExamTimetableGenerationRun::getConflictCount),
                  field("Generated at", ExamTimetableGenerationRun::getGeneratedAt),
                  field("Published at", ExamTimetableGenerationRun::getPublishedAt))),
          Map.entry(
              "exam-timetable-entries",
              CompactRecord.of(
                  ExamMasterTimetableEntry.class,
                  "Timetable entry",
                  field("Module name", ExamMasterTimetableEntry::getModuleName),
                  field("Module code", ExamMasterTimetableEntry::getModuleCode),
                  field("Candidate count", ExamMasterTimetableEntry::getCandidateCount),
                  field("Scheduled starts at", ExamMasterTimetableEntry::getScheduledStartsAt),
                  field("Scheduled ends at", ExamMasterTimetableEntry::getScheduledEndsAt))),
          Map.entry(
              "exam-timetable-venue-allocations",
              CompactRecord.of(
                  ExamTimetableVenueAllocation.class,
                  "Exam venue allocation",
                  field("Allocated capacity", ExamTimetableVenueAllocation::getAllocatedCapacity),
                  field("Record ID", ExamTimetableVenueAllocation::getId))),
          Map.entry(
              "exam-attendance-sessions",
              CompactRecord.of(
                  ExamAttendanceSession.class,
                  "Attendance session",
                  field("Status", ExamAttendanceSession::getStatus),
                  field(
                      "Expected candidate count", ExamAttendanceSession::getExpectedCandidateCount),
                  field("Present candidate count", ExamAttendanceSession::getPresentCandidateCount),
                  field("Absent candidate count", ExamAttendanceSession::getAbsentCandidateCount),
                  field("Excused candidate count", ExamAttendanceSession::getExcusedCandidateCount),
                  field("Opened at", ExamAttendanceSession::getOpenedAt),
                  field("Closed at", ExamAttendanceSession::getClosedAt))),
          Map.entry(
              "exam-attendance-records",
              CompactRecord.of(
                  ExamAttendanceRecord.class,
                  "Attendance record",
                  field("Attendance status", ExamAttendanceRecord::getAttendanceStatus),
                  field("Recorded at", ExamAttendanceRecord::getRecordedAt))),
          Map.entry(
              "exam-incidents",
              CompactRecord.of(
                  ExamIncidentReport.class,
                  "Exam incident",
                  field("Status", ExamIncidentReport::getStatus),
                  field("Description", ExamIncidentReport::getDescription),
                  field("Incident number", ExamIncidentReport::getIncidentNumber),
                  field("Incident type", ExamIncidentReport::getIncidentType),
                  field("Severity", ExamIncidentReport::getSeverity),
                  field("Occurred at", ExamIncidentReport::getOccurredAt),
                  field("Reported at", ExamIncidentReport::getReportedAt),
                  field("Reviewed at", ExamIncidentReport::getReviewedAt),
                  field("Resolved at", ExamIncidentReport::getResolvedAt),
                  field("Resolution", ExamIncidentReport::getResolution))));

  private final EntityManager entityManager;

  public CompactRegisterController(EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @PreAuthorize("hasAnyAuthority('PERM_EXAMS_SETUP_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"EXAMS_SETUP_READ"})
  @GetMapping(
      "/{kind:exam-venue-types|exam-sessions|exam-session-slots|exam-venues|exam-venue-availability|module-exam-requirements}/{id}")
  public CompactRecord.Result readExamVenueTypes(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_EXAMS_RUN_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"EXAMS_RUN_READ"})
  @GetMapping(
      "/{kind:exam-timetable-runs|exam-timetable-entries|exam-timetable-venue-allocations}/{id}")
  public CompactRecord.Result readExamTimetableRuns(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_EXAMS_INVIGILATION_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"EXAMS_INVIGILATION_READ"})
  @GetMapping("/{kind:exam-attendance-sessions|exam-attendance-records|exam-incidents}/{id}")
  public CompactRecord.Result readExamAttendanceSessions(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }
}
