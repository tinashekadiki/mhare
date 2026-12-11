package zw.ac.uz.emhare.dining.api.controller;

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
import zw.ac.uz.emhare.dining.operations.domain.model.DiningWorkflowEvent;
import zw.ac.uz.emhare.dining.operations.domain.model.MealAttendanceEvent;
import zw.ac.uz.emhare.dining.operations.domain.model.MealServiceSession;
import zw.ac.uz.emhare.dining.operations.domain.model.StudentDietaryRequirement;
import zw.ac.uz.emhare.dining.operations.domain.model.StudentDiningAssignment;
import zw.ac.uz.emhare.dining.setup.domain.model.DiningAttendantAssignment;
import zw.ac.uz.emhare.dining.setup.domain.model.DiningHall;
import zw.ac.uz.emhare.dining.setup.domain.model.DiningHallAssignmentRule;
import zw.ac.uz.emhare.dining.setup.domain.model.DiningPlan;
import zw.ac.uz.emhare.dining.setup.domain.model.DiningPlanMeal;
import zw.ac.uz.emhare.dining.setup.domain.model.MealOption;
import zw.ac.uz.emhare.dining.setup.domain.model.MealServiceTime;

/** Details and recorded revisions for the service's administrative registers. @author Tinashe K */
@RestController
@Transactional(readOnly = true)
@RequestMapping("/api/dining/compact-records")
public class CompactRegisterController {
  private static final Map<String, CompactRecord> RECORDS =
      Map.ofEntries(
          Map.entry(
              "dining-halls",
              CompactRecord.of(
                  DiningHall.class,
                  "Dining hall",
                  field("Name", DiningHall::getName),
                  field("Code", DiningHall::getCode),
                  field("Location description", DiningHall::getLocationDescription),
                  field("Service capacity", DiningHall::getServiceCapacity),
                  field("Active", DiningHall::isActive))),
          Map.entry(
              "meal-options",
              CompactRecord.of(
                  MealOption.class,
                  "Meal option",
                  field("Name", MealOption::getName),
                  field("Code", MealOption::getCode),
                  field("Description", MealOption::getDescription),
                  field("Meal category", MealOption::getMealCategory),
                  field("Active", MealOption::isActive))),
          Map.entry(
              "meal-service-times",
              CompactRecord.of(
                  MealServiceTime.class,
                  "Meal service time",
                  field("Day of week", MealServiceTime::getDayOfWeek),
                  field("Service opens at", MealServiceTime::getServiceOpensAt),
                  field("Service closes at", MealServiceTime::getServiceClosesAt),
                  field("Grace closes at", MealServiceTime::getGraceClosesAt),
                  field("Active", MealServiceTime::isActive))),
          Map.entry(
              "dining-plans",
              CompactRecord.of(
                  DiningPlan.class,
                  "Dining plan",
                  field("Name", DiningPlan::getName),
                  field("Code", DiningPlan::getCode),
                  field("Status", DiningPlan::getStatus),
                  field("Description", DiningPlan::getDescription),
                  field("Plan version", DiningPlan::getPlanVersion),
                  field("Valid from", DiningPlan::getValidFrom),
                  field("Valid until", DiningPlan::getValidUntil),
                  field("Approved at", DiningPlan::getApprovedAt))),
          Map.entry(
              "dining-plan-meals",
              CompactRecord.of(
                  DiningPlanMeal.class,
                  "Dining plan meal",
                  field("Servings per service", DiningPlanMeal::getServingsPerService),
                  field("Monday", DiningPlanMeal::isMonday),
                  field("Tuesday", DiningPlanMeal::isTuesday),
                  field("Wednesday", DiningPlanMeal::isWednesday),
                  field("Thursday", DiningPlanMeal::isThursday),
                  field("Friday", DiningPlanMeal::isFriday),
                  field("Saturday", DiningPlanMeal::isSaturday),
                  field("Sunday", DiningPlanMeal::isSunday))),
          Map.entry(
              "dining-hall-assignment-rules",
              CompactRecord.of(
                  DiningHallAssignmentRule.class,
                  "Dining hall assignment rule",
                  field("Rule dimension", DiningHallAssignmentRule::getRuleDimension),
                  field("Comparison operator", DiningHallAssignmentRule::getComparisonOperator),
                  field("Comparison value", DiningHallAssignmentRule::getComparisonValue),
                  field("Priority rank", DiningHallAssignmentRule::getPriorityRank),
                  field("Active", DiningHallAssignmentRule::isActive))),
          Map.entry(
              "dining-attendants",
              CompactRecord.of(
                  DiningAttendantAssignment.class,
                  "Dining attendant assignment",
                  field("Staff number", DiningAttendantAssignment::getStaffNumber),
                  field("Staff name", DiningAttendantAssignment::getStaffName),
                  field("Effective from", DiningAttendantAssignment::getEffectiveFrom),
                  field("Effective until", DiningAttendantAssignment::getEffectiveUntil),
                  field("Role code", DiningAttendantAssignment::getRoleCode),
                  field("Active", DiningAttendantAssignment::isActive))),
          Map.entry(
              "student-dining-assignments",
              CompactRecord.of(
                  StudentDiningAssignment.class,
                  "Student dining assignment",
                  field("Student number", StudentDiningAssignment::getStudentNumber),
                  field("Programme code", StudentDiningAssignment::getProgrammeCode),
                  field("Status", StudentDiningAssignment::getStatus),
                  field("Assignment number", StudentDiningAssignment::getAssignmentNumber),
                  field("Student name", StudentDiningAssignment::getStudentName),
                  field("Academic period code", StudentDiningAssignment::getAcademicPeriodCode),
                  field("Student group code", StudentDiningAssignment::getStudentGroupCode),
                  field("Effective from", StudentDiningAssignment::getEffectiveFrom),
                  field("Effective until", StudentDiningAssignment::getEffectiveUntil),
                  field("Approved at", StudentDiningAssignment::getApprovedAt))),
          Map.entry(
              "dietary-requirements",
              CompactRecord.of(
                  StudentDietaryRequirement.class,
                  "Dietary requirement",
                  field("Student number", StudentDietaryRequirement::getStudentNumber),
                  field("Status", StudentDietaryRequirement::getStatus),
                  field("Description", StudentDietaryRequirement::getDescription),
                  field("Requirement code", StudentDietaryRequirement::getRequirementCode),
                  field("Severity", StudentDietaryRequirement::getSeverity),
                  field("Effective from", StudentDietaryRequirement::getEffectiveFrom),
                  field("Effective until", StudentDietaryRequirement::getEffectiveUntil),
                  field("Resolved at", StudentDietaryRequirement::getResolvedAt))),
          Map.entry(
              "meal-service-sessions",
              CompactRecord.of(
                  MealServiceSession.class,
                  "Meal service session",
                  field("Status", MealServiceSession::getStatus),
                  field("Session number", MealServiceSession::getSessionNumber),
                  field("Service date", MealServiceSession::getServiceDate),
                  field("Scheduled opens at", MealServiceSession::getScheduledOpensAt),
                  field("Scheduled closes at", MealServiceSession::getScheduledClosesAt),
                  field("Opened at", MealServiceSession::getOpenedAt),
                  field("Closed at", MealServiceSession::getClosedAt),
                  field("Reconciled at", MealServiceSession::getReconciledAt),
                  field("Expected servings", MealServiceSession::getExpectedServings),
                  field("Counted servings", MealServiceSession::getCountedServings))),
          Map.entry(
              "meal-attendance-events",
              CompactRecord.of(
                  MealAttendanceEvent.class,
                  "Meal attendance event",
                  field("Student number", MealAttendanceEvent::getStudentNumber),
                  field("Event number", MealAttendanceEvent::getEventNumber),
                  field("Student name", MealAttendanceEvent::getStudentName),
                  field("Outcome", MealAttendanceEvent::getOutcome),
                  field("Captured at", MealAttendanceEvent::getCapturedAt),
                  field("Capture channel", MealAttendanceEvent::getCaptureChannel))),
          Map.entry(
              "dining-workflow-events",
              CompactRecord.of(
                  DiningWorkflowEvent.class,
                  "Dining workflow event",
                  field("Aggregate type", DiningWorkflowEvent::getAggregateType),
                  field("Previous state", DiningWorkflowEvent::getPreviousState),
                  field("New state", DiningWorkflowEvent::getNewState),
                  field("Event type", DiningWorkflowEvent::getEventType),
                  field("Occurred at", DiningWorkflowEvent::getOccurredAt))));

  private final EntityManager entityManager;

  public CompactRegisterController(EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @PreAuthorize("hasAnyAuthority('PERM_DINING_SETUP_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"DINING_SETUP_READ"})
  @GetMapping(
      "/{kind:dining-halls|meal-options|meal-service-times|dining-plans|dining-plan-meals|dining-hall-assignment-rules|dining-attendants}/{id}")
  public CompactRecord.Result readDiningHalls(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_DINING_OPERATION_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"DINING_OPERATION_READ"})
  @GetMapping(
      "/{kind:student-dining-assignments|dietary-requirements|meal-service-sessions|meal-attendance-events|dining-workflow-events}/{id}")
  public CompactRecord.Result readStudentDiningAssignments(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }
}
