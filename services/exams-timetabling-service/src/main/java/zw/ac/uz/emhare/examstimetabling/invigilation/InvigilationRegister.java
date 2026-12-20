package zw.ac.uz.emhare.examstimetabling.invigilation;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.examstimetabling.invigilation.api.model.ExamInvigilationApiModels.*;
import zw.ac.uz.emhare.examstimetabling.invigilation.domain.model.*;
import zw.ac.uz.emhare.examstimetabling.timetable.domain.model.*;

/** Published room controls with separately pageable evidence. @author Tinashe K */
@Service
@Transactional(readOnly = true)
public class InvigilationRegister {
  private final EntityManager manager;
  private final GovernedExamInvigilationService service;

  public InvigilationRegister(EntityManager manager, GovernedExamInvigilationService service) {
    this.manager = manager;
    this.service = service;
  }

  public CampusRegister.SummaryPage rooms(Map<String, String> params) {
    return new CampusRegister<ExamTimetableVenueAllocation>(
            manager,
            params,
            ExamTimetableVenueAllocation.class,
            this::room,
            "r.masterTimetableEntry.scheduledStartsAt")
        .join("left join ExamAttendanceSession s on s.venueAllocation=r and s.deletedAt is null")
        .restrict(
            "r.masterTimetableEntry.generationRun.status='PUBLISHED' and"
                + " r.masterTimetableEntry.generationRun.deletedAt is null and"
                + " r.masterTimetableEntry.deletedAt is null")
        .column(
            "moduleCode", "r.masterTimetableEntry.moduleCode", "r.masterTimetableEntry.moduleName")
        .column("venueCode", "r.venue.code", "r.venue.name")
        .column("runNumber", "r.masterTimetableEntry.generationRun.runNumber")
        .column("startsAt", "r.masterTimetableEntry.scheduledStartsAt")
        .scope("status", "coalesce(cast(s.status as string),'NOT_OPENED')=:status", String::trim)
        .column("status", "coalesce(cast(s.status as string),'NOT_OPENED')")
        .metric("open", "count(case when s.status='OPEN' then 1 end)")
        .metric("notOpened", "count(case when s.id is null then 1 end)")
        .metric(
            "outstanding",
            "coalesce(sum((select count(a) from ExamAttendanceRecord a where a.attendanceSession=s"
                + " and a.deletedAt is null and a.attendanceStatus='EXPECTED')),0)")
        .metric(
            "unresolved",
            "coalesce(sum((select count(i) from ExamIncidentReport i where i.attendanceSession=s"
                + " and i.deletedAt is null and i.status<>'RESOLVED')),0)")
        .summaryPage(false);
  }

  private VenueOperationSummary room(ExamTimetableVenueAllocation allocation) {
    var entry = allocation.getMasterTimetableEntry();
    var run = entry.getGenerationRun();
    var session =
        manager
            .createQuery(
                "select s from ExamAttendanceSession s where s.venueAllocation=:allocation and"
                    + " s.deletedAt is null",
                ExamAttendanceSession.class)
            .setParameter("allocation", allocation)
            .getSingleResultOrNull();
    return new VenueOperationSummary(
        allocation.getId(),
        run.getId(),
        run.getRunNumber(),
        entry.getId(),
        entry.getModuleCode(),
        entry.getModuleName(),
        entry.getScheduledStartsAt(),
        entry.getScheduledEndsAt(),
        allocation.getVenue().getId(),
        allocation.getVenue().getCode(),
        allocation.getVenue().getName(),
        allocation.getVenue().getCampusName(),
        allocation.getAllocatedCapacity(),
        session == null ? null : sessionHeader(session));
  }

  private AttendanceSessionSummary sessionHeader(ExamAttendanceSession session) {
    var counts =
        new EnumMap<ExamAttendanceRecord.Status, Integer>(ExamAttendanceRecord.Status.class);
    var rows =
        manager
            .createQuery(
                "select a.attendanceStatus,count(a) from ExamAttendanceRecord a where"
                    + " a.attendanceSession=:session and a.deletedAt is null group by"
                    + " a.attendanceStatus",
                Object[].class)
            .setParameter("session", session)
            .getResultList();
    for (var row : rows)
      counts.put((ExamAttendanceRecord.Status) row[0], ((Long) row[1]).intValue());
    return new AttendanceSessionSummary(
        session.getId(),
        session.getStatus(),
        session.getExpectedCandidateCount(),
        counts.getOrDefault(ExamAttendanceRecord.Status.PRESENT, 0),
        counts.getOrDefault(ExamAttendanceRecord.Status.ABSENT, 0),
        counts.getOrDefault(ExamAttendanceRecord.Status.EXCUSED, 0),
        counts.getOrDefault(ExamAttendanceRecord.Status.EXPECTED, 0),
        session.getOpenedByUserId(),
        session.getOpenedAt(),
        session.getOpeningReason(),
        session.getClosedByUserId(),
        session.getClosedAt(),
        session.getClosureReason(),
        session.getVersion(),
        List.of(),
        List.of());
  }

  private <T> CampusRegister<T> scoped(CampusRegister<T> register, Map<String, String> params) {
    if (!params.containsKey("parentId"))
      throw new IllegalArgumentException("Choose an attendance session.");
    return register
        .scope("parentId", "r.attendanceSession.id=:parentId", UUID::fromString)
        .restrict(
            "r.attendanceSession.deletedAt is null and"
                + " r.attendanceSession.venueAllocation.masterTimetableEntry.generationRun.status='PUBLISHED'");
  }

  public CampusRegister.Page attendance(Map<String, String> params, boolean lookup) {
    return scoped(
            new CampusRegister<ExamAttendanceRecord>(
                manager,
                params,
                ExamAttendanceRecord.class,
                service::attendanceRecordView,
                "r.studentTimetableEntry.seatNumber"),
            params)
        .column("studentNumber", "r.studentTimetableEntry.studentNumber")
        .column("seatNumber", "r.studentTimetableEntry.seatNumber")
        .columns("attendanceStatus", "evidenceNotes")
        .lookup("1=1")
        .lookupField("studentTimetableEntryId", "r.studentTimetableEntry.id")
        .lookupField("studentNumber", "r.studentTimetableEntry.studentNumber")
        .lookupField("seatNumber", "r.studentTimetableEntry.seatNumber")
        .page(lookup);
  }

  public CampusRegister.Page incidents(Map<String, String> params) {
    return scoped(
            new CampusRegister<ExamIncidentReport>(
                manager,
                params,
                ExamIncidentReport.class,
                service::incidentView,
                "r.occurredAt desc"),
            params)
        .columns(
            "incidentNumber", "description", "incidentType", "severity", "occurredAt", "status")
        .page(false);
  }
}
