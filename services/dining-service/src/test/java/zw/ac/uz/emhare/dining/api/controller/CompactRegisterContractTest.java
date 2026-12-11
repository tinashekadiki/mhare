package zw.ac.uz.emhare.dining.api.controller;

import static org.mockito.Mockito.mock;

import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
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
        "/api/dining/compact-records",
        Map.ofEntries(
            Map.entry("dining-halls", DiningHall.class),
            Map.entry("meal-options", MealOption.class),
            Map.entry("meal-service-times", MealServiceTime.class),
            Map.entry("dining-plans", DiningPlan.class),
            Map.entry("dining-plan-meals", DiningPlanMeal.class),
            Map.entry("dining-hall-assignment-rules", DiningHallAssignmentRule.class),
            Map.entry("dining-attendants", DiningAttendantAssignment.class),
            Map.entry("student-dining-assignments", StudentDiningAssignment.class),
            Map.entry("dietary-requirements", StudentDietaryRequirement.class),
            Map.entry("meal-service-sessions", MealServiceSession.class),
            Map.entry("meal-attendance-events", MealAttendanceEvent.class),
            Map.entry("dining-workflow-events", DiningWorkflowEvent.class)));
  }
}
