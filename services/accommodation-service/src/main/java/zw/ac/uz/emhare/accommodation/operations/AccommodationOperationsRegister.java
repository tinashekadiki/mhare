package zw.ac.uz.emhare.accommodation.operations;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.accommodation.operations.api.model.AccommodationOperationsApiModels.*;
import zw.ac.uz.emhare.accommodation.operations.domain.model.*;
import zw.ac.uz.emhare.common.persistence.CampusRegister;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class AccommodationOperationsRegister {
  private final EntityManager manager;
  private final AccommodationOperationsService service;

  public AccommodationOperationsRegister(
      EntityManager manager, AccommodationOperationsService service) {
    this.manager = manager;
    this.service = service;
  }

  public Map<String, Map<String, Long>> summary(Map<String, String> params) {
    var result = new LinkedHashMap<String, Map<String, Long>>();
    for (String resource :
        List.of("applications", "rates", "waitlistEntries", "allocations", "allocationEvents"))
      result.put(resource, query(resource, params).totals());
    return result;
  }

  public CampusRegister.Page page(String resource, Map<String, String> params, boolean lookup) {
    return query(resource, params).page(lookup);
  }

  private CampusRegister<?> query(String resource, Map<String, String> params) {

    return switch (resource) {
      case "applications" ->
          new CampusRegister<AccommodationApplication>(
                  manager,
                  params,
                  AccommodationApplication.class,
                  service::view,
                  "r.submittedAt desc")
              .columns(
                  "applicationNumber",
                  "studentNumber",
                  "studentName",
                  "programmeCode",
                  "programmeName",
                  "paymentState",
                  "priorityScore",
                  "status")
              .period("r.applicationPeriod.academicPeriodId")
              .metric("submitted", "count(case when r.status='SUBMITTED' then 1 end)")
              .lookup(
                  "r.status in ('ELIGIBLE','WAITLISTED')",
                  "applicationNumber",
                  "studentNumber",
                  "studentName",
                  "status")
              .lookupField("applicationPeriodId", "r.applicationPeriod.id")
              .lookupField("occupancyStartsOn", "r.applicationPeriod.occupancyStartsOn")
              .lookupField("occupancyEndsOn", "r.applicationPeriod.occupancyEndsOn");
      case "rates" ->
          new CampusRegister<AccommodationRate>(
                  manager, params, AccommodationRate.class, service::view, "r.effectiveFrom desc")
              .columns(
                  "rateVersion",
                  "indicativeTransactionAmount",
                  "transactionCurrencyCode",
                  "ratingStatus",
                  "status")
              .column("applicationPeriodCode", "r.applicationPeriod.code")
              .column("roomTypeCode", "r.roomType.code")
              .period("r.applicationPeriod.academicPeriodId")
              .lookup(
                  "r.status='ACTIVE' and r.ratingStatus='RATED'",
                  "indicativeTransactionAmount",
                  "transactionCurrencyCode",
                  "ratingStatus",
                  "status")
              .lookupField("applicationPeriodId", "r.applicationPeriod.id")
              .lookupField("applicationPeriodCode", "r.applicationPeriod.code")
              .lookupField("roomTypeId", "r.roomType.id")
              .lookupField("roomTypeCode", "r.roomType.code");
      case "waitlistEntries" ->
          new CampusRegister<AccommodationWaitlistEntry>(
                  manager,
                  params,
                  AccommodationWaitlistEntry.class,
                  service::view,
                  "r.waitlistPosition")
              .columns("waitlistPosition", "priorityScore", "status", "enteredAt")
              .column("applicationNumber", "r.application.applicationNumber")
              .column("applicationPeriodCode", "r.applicationPeriod.code")
              .period("r.applicationPeriod.academicPeriodId")
              .metric("active", "count(case when r.status='ACTIVE' then 1 end)");
      case "allocations" ->
          new CampusRegister<RoomAllocation>(
                  manager, params, RoomAllocation.class, service::view, "r.allocatedAt desc")
              .columns(
                  "allocationNumber",
                  "occupancyStartsOn",
                  "occupancyEndsOn",
                  "billingStatus",
                  "status")
              .column("studentNumber", "r.application.studentNumber")
              .column("studentName", "r.application.studentName")
              .column("roomCode", "r.room.code")
              .period("r.application.applicationPeriod.academicPeriodId")
              .metric("proposed", "count(case when r.status='PROPOSED' then 1 end)")
              .metric("allocated", "count(case when r.status='ALLOCATED' then 1 end)")
              .metric("checked_in", "count(case when r.status='CHECKED_IN' then 1 end)")
              .scope("studentId", "r.application.studentId=:studentId", UUID::fromString)
              .lookup("r.status in ('ALLOCATED','CHECKED_IN')", "allocationNumber", "status")
              .lookupField("studentNumber", "r.application.studentNumber")
              .lookupField("residenceHallCode", "r.room.residenceHall.code")
              .lookupField("roomCode", "r.room.code");
      case "allocationEvents" ->
          new CampusRegister<RoomAllocationEvent>(
                  manager, params, RoomAllocationEvent.class, service::view, "r.occurredAt desc")
              .columns("occurredAt", "eventType", "previousStatus", "newStatus", "reason")
              .column("allocationNumber", "r.allocation.allocationNumber")
              .period("r.allocation.application.applicationPeriod.academicPeriodId");

      default -> throw new IllegalArgumentException("Unknown register: " + resource);
    };
  }
}
