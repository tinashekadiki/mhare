package zw.ac.uz.emhare.dining.operations;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.dining.operations.api.model.DiningOperationsApiModels.*;
import zw.ac.uz.emhare.dining.operations.domain.model.*;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class DiningOperationsRegister {
  private final EntityManager manager;
  private final DiningOperationsService service;

  public DiningOperationsRegister(EntityManager manager, DiningOperationsService service) {
    this.manager = manager;
    this.service = service;
  }

  public Map<String, Map<String, Long>> summary(Map<String, String> params) {
    var result = new LinkedHashMap<String, Map<String, Long>>();
    for (String resource :
        List.of(
            "assignments", "dietaryRequirements", "sessions", "attendanceEvents", "workflowEvents"))
      result.put(resource, query(resource, params).totals());
    result.put("attendanceStatistics", Map.of("total", statistics(params).totalElements()));
    return result;
  }

  public CampusRegister.Page page(String resource, Map<String, String> params, boolean lookup) {
    if (resource.equals("attendanceStatistics") && !lookup) return statistics(params);
    return query(resource, params).page(lookup);
  }

  private CampusRegister.Page statistics(Map<String, String> params) {
    var page =
        RegisterQuery.page(
            Integer.parseInt(params.getOrDefault("page", "0")),
            Integer.parseInt(params.getOrDefault("size", "25")));
    var criteria =
        RegisterQuery.sql(
            List.of("dimension", "groupCode", "admitted", "denied", "reversed", "netAdmitted"),
            params);
    String sql =
        """
select * from (
  select a.academic_period_code as report_id,'ACADEMIC_PERIOD' as c0,a.academic_period_code c1,
    count(*) filter (where e.outcome='ADMITTED') c2,count(*) filter (where e.outcome='DENIED') c3,
    count(r.id) c4,count(*) filter (where e.outcome='ADMITTED' and r.id is null) c5
  from meal_attendance_events e
  join student_dining_assignments a on a.id=e.student_dining_assignment_id and a.deleted_at is null
  join meal_service_sessions s on s.id=e.meal_service_session_id and s.deleted_at is null
  left join meal_attendance_reversals r on r.meal_attendance_event_id=e.id and r.deleted_at is null
  where e.deleted_at is null and a.academic_period_code=?
  group by a.academic_period_code
) grouped where true
""";
    var query = manager.createNativeQuery(sql + criteria.where() + criteria.order());
    query.setParameter(1, params.getOrDefault("academicPeriodCode", ""));
    for (int i = 0; i < criteria.values().size(); i++)
      query.setParameter(i + 2, criteria.values().get(i));
    List<?> rows = query.getResultList();
    if (rows.isEmpty() || page.getPageNumber() > 0)
      return new CampusRegister.Page(List.of(), rows.size());
    Object[] item = (Object[]) rows.getFirst();
    return new CampusRegister.Page(
        List.of(
            new AttendanceStatisticSummary(
                (String) item[1],
                (String) item[2],
                ((Number) item[3]).longValue(),
                ((Number) item[4]).longValue(),
                ((Number) item[5]).longValue(),
                ((Number) item[6]).longValue())),
        1);
  }

  private CampusRegister<?> query(String resource, Map<String, String> params) {

    return switch (resource) {
      case "assignments" ->
          new CampusRegister<StudentDiningAssignment>(
                  manager,
                  params,
                  StudentDiningAssignment.class,
                  service::view,
                  "r.effectiveFrom desc")
              .columns(
                  "assignmentNumber",
                  "studentNumber",
                  "studentName",
                  "academicPeriodCode",
                  "billingStatus",
                  "status")
              .column("diningHallCode", "r.diningHall.code")
              .column("diningPlanCode", "r.diningPlan.code")
              .period("r.academicPeriodId")
              .metric("active", "count(case when r.status='ACTIVE' then 1 end)");
      case "dietaryRequirements" ->
          new CampusRegister<StudentDietaryRequirement>(
                  manager,
                  params,
                  StudentDietaryRequirement.class,
                  service::view,
                  "r.studentNumber")
              .columns(
                  "studentNumber",
                  "requirementCode",
                  "description",
                  "severity",
                  "effectiveFrom",
                  "effectiveUntil",
                  "status")
              .metric("active", "count(case when r.status='ACTIVE' then 1 end)")
              .scope(
                  "academicPeriodId",
                  "exists(select 1 from StudentDiningAssignment a where a.studentId=r.studentId and"
                      + " a.academicPeriodId=:academicPeriodId)",
                  UUID::fromString)
              .scope("studentId", "r.studentId=:studentId", UUID::fromString)
              .scope("status", "cast(r.status as string)=:status", String::valueOf);
      case "sessions" ->
          new CampusRegister<MealServiceSession>(
                  manager,
                  params,
                  MealServiceSession.class,
                  service::view,
                  "r.serviceDate desc, r.scheduledOpensAt desc")
              .columns(
                  "sessionNumber",
                  "serviceDate",
                  "scheduledOpensAt",
                  "scheduledClosesAt",
                  "expectedServings",
                  "status")
              .column("diningHallCode", "r.diningHall.code")
              .column("mealOptionCode", "r.mealOption.code")
              .dates("r.serviceDate")
              .metric("open", "count(case when r.status='OPEN' then 1 end)")
              .column(
                  "netAdmitted",
                  "(select count(e) from MealAttendanceEvent e where e.session=r and"
                      + " e.outcome='ADMITTED' and not exists(select 1 from MealAttendanceReversal"
                      + " rev where rev.event=e))")
              .lookup("r.status='OPEN'", "sessionNumber", "status")
              .lookupField("diningHallCode", "r.diningHall.code")
              .lookupField("mealOptionCode", "r.mealOption.code");
      case "attendanceEvents" ->
          new CampusRegister<MealAttendanceEvent>(
                  manager, params, MealAttendanceEvent.class, service::view, "r.capturedAt desc")
              .columns(
                  "eventNumber",
                  "studentNumber",
                  "studentName",
                  "outcome",
                  "denialReason",
                  "captureChannel",
                  "capturedAt")
              .column("sessionNumber", "r.session.sessionNumber")
              .dates("r.session.serviceDate")
              .column(
                  "reversed",
                  "case when exists(select 1 from MealAttendanceReversal rev where rev.event=r)"
                      + " then 'Reversed' else 'Original' end")
              .metric(
                  "today",
                  "count(case when r.outcome='ADMITTED' and cast(r.capturedAt as date)=current_date"
                      + " and not exists(select 1 from MealAttendanceReversal rev where"
                      + " rev.event=r) then 1 end)");
      case "workflowEvents" ->
          new CampusRegister<DiningWorkflowEvent>(
                  manager, params, DiningWorkflowEvent.class, service::view, "r.occurredAt desc")
              .columns(
                  "occurredAt", "aggregateType", "eventType", "previousState", "newState", "reason")
              .scope(
                  "academicPeriodId",
                  "(r.aggregateType<>'DINING_ASSIGNMENT' or r.aggregateId in(select a.id from"
                      + " StudentDiningAssignment a where a.academicPeriodId=:academicPeriodId))",
                  UUID::fromString)
              .scope(
                  "startDate",
                  "(r.aggregateType<>'MEAL_SESSION' or r.aggregateId in(select s.id from"
                      + " MealServiceSession s where s.serviceDate>=:startDate))",
                  java.time.LocalDate::parse)
              .scope(
                  "endDate",
                  "(r.aggregateType<>'MEAL_SESSION' or r.aggregateId in(select s.id from"
                      + " MealServiceSession s where s.serviceDate<=:endDate))",
                  java.time.LocalDate::parse)
              .restrict("r.aggregateType in ('DINING_ASSIGNMENT','MEAL_SESSION')");

      default -> throw new IllegalArgumentException("Unknown register: " + resource);
    };
  }
}
