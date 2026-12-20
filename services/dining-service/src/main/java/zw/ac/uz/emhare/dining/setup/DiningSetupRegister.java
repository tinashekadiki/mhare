package zw.ac.uz.emhare.dining.setup;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.dining.setup.api.model.DiningSetupApiModels.*;
import zw.ac.uz.emhare.dining.setup.domain.model.*;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class DiningSetupRegister {
  private final EntityManager manager;
  private final DiningSetupService service;

  public DiningSetupRegister(EntityManager manager, DiningSetupService service) {
    this.manager = manager;
    this.service = service;
  }

  public Map<String, Map<String, Long>> summary(Map<String, String> params) {
    var result = new LinkedHashMap<String, Map<String, Long>>();
    for (String resource :
        List.of(
            "diningHalls",
            "mealOptions",
            "serviceTimes",
            "diningPlans",
            "planMeals",
            "hallAssignmentRules",
            "attendantAssignments")) result.put(resource, query(resource, params).totals());
    return result;
  }

  public CampusRegister.Page page(String resource, Map<String, String> params, boolean lookup) {
    return query(resource, params).page(lookup);
  }

  private CampusRegister<?> query(String resource, Map<String, String> params) {

    return switch (resource) {
      case "diningHalls" ->
          new CampusRegister<DiningHall>(manager, params, DiningHall.class, service::view, "r.code")
              .columns("code", "name", "locationDescription", "serviceCapacity")
              .column("active", "case when r.active=true then 'Active' else 'Inactive' end")
              .metric("active", "count(case when r.active=true then 1 end)")
              .lookup("r.active=true", "code", "name", "active");
      case "mealOptions" ->
          new CampusRegister<MealOption>(manager, params, MealOption.class, service::view, "r.code")
              .columns("code", "name", "mealCategory", "description")
              .column("active", "case when r.active=true then 'Active' else 'Inactive' end")
              .lookup("r.active=true", "code", "name", "active");
      case "serviceTimes" ->
          new CampusRegister<MealServiceTime>(
                  manager, params, MealServiceTime.class, service::view, "r.diningHall.code")
              .columns("dayOfWeek", "serviceOpensAt", "serviceClosesAt", "graceClosesAt")
              .column("diningHallCode", "r.diningHall.code")
              .column("mealOptionCode", "r.mealOption.code")
              .column("active", "case when r.active=true then 'Active' else 'Inactive' end");
      case "diningPlans" ->
          new CampusRegister<DiningPlan>(
                  manager, params, DiningPlan.class, service::view, "r.code, r.planVersion desc")
              .columns("code", "planVersion", "name", "validFrom", "validUntil", "status")
              .metric("active", "count(case when r.status='ACTIVE' then 1 end)")
              .scope("status", "cast(r.status as string)=:status", String::valueOf)
              .lookup(
                  "r.status in ('DRAFT','ACTIVE')",
                  "code",
                  "name",
                  "planVersion",
                  "validFrom",
                  "validUntil",
                  "status");
      case "planMeals" ->
          new CampusRegister<DiningPlanMeal>(
                  manager, params, DiningPlanMeal.class, service::view, "r.diningPlan.code")
              .columns("servingsPerService")
              .column("diningPlanCode", "r.diningPlan.code")
              .column("mealOptionCode", "r.mealOption.code")
              .column(
                  "serviceDays",
                  "concat(case when r.monday then 'Mon ' else '' end,case when r.tuesday then 'Tue"
                      + " ' else '' end,case when r.wednesday then 'Wed ' else '' end,case when"
                      + " r.thursday then 'Thu ' else '' end,case when r.friday then 'Fri ' else ''"
                      + " end,case when r.saturday then 'Sat ' else '' end,case when r.sunday then"
                      + " 'Sun ' else '' end)");
      case "hallAssignmentRules" ->
          new CampusRegister<DiningHallAssignmentRule>(
                  manager, params, DiningHallAssignmentRule.class, service::view, "r.priorityRank")
              .columns("priorityRank", "ruleDimension", "comparisonOperator", "comparisonValue")
              .column("diningHallCode", "r.diningHall.code")
              .column("active", "case when r.active=true then 'Active' else 'Inactive' end");
      case "attendantAssignments" ->
          new CampusRegister<DiningAttendantAssignment>(
                  manager, params, DiningAttendantAssignment.class, service::view, "r.staffNumber")
              .columns("staffNumber", "staffName", "roleCode", "effectiveFrom", "effectiveUntil")
              .column("diningHallCode", "r.diningHall.code")
              .column("active", "case when r.active=true then 'Active' else 'Inactive' end")
              .metric("active", "count(case when r.active=true then 1 end)");

      default -> throw new IllegalArgumentException("Unknown register: " + resource);
    };
  }
}
