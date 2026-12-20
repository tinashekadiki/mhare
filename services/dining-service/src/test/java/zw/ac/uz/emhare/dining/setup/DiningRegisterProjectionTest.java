package zw.ac.uz.emhare.dining.setup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.time.Clock;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.dining.setup.domain.model.DiningPlan;
import zw.ac.uz.emhare.dining.setup.domain.model.DiningPlanMeal;
import zw.ac.uz.emhare.dining.setup.domain.model.MealOption;

/** Validates the one-based weekday projection returned to the plan register. @author Tinashe K */
class DiningRegisterProjectionTest {
  @Test
  void retainsOnlyConfiguredServiceDaysAcrossWeekdaysAndWeekends() {
    var service =
        new DiningSetupService(null, null, null, null, null, null, null, Clock.systemUTC());
    var plan = mock(DiningPlan.class);
    var option = mock(MealOption.class);
    when(plan.getStatus()).thenReturn(DiningPlan.Status.DRAFT);
    when(option.isActive()).thenReturn(true);
    var weekdays =
        new DiningPlanMeal(
            plan, option, 2, new boolean[] {true, true, true, true, true, false, false});
    var weekend =
        new DiningPlanMeal(
            plan, option, 1, new boolean[] {false, false, false, false, false, true, true});
    assertThat(service.view(weekdays).serviceDays()).containsExactly(1, 2, 3, 4, 5);
    assertThat(service.view(weekend).serviceDays()).containsExactly(6, 7);
  }
}
