package zw.ac.uz.emhare.accommodation.setup;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.accommodation.setup.api.model.AccommodationSetupApiModels.*;
import zw.ac.uz.emhare.accommodation.setup.domain.model.*;
import zw.ac.uz.emhare.common.persistence.CampusRegister;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class AccommodationSetupRegister {
  private final EntityManager manager;
  private final AccommodationSetupService service;

  public AccommodationSetupRegister(EntityManager manager, AccommodationSetupService service) {
    this.manager = manager;
    this.service = service;
  }

  public Map<String, Map<String, Long>> summary(Map<String, String> params) {
    var result = new LinkedHashMap<String, Map<String, Long>>();
    for (String resource :
        List.of("premises", "roomTypes", "residenceHalls", "rooms", "applicationPeriods"))
      result.put(resource, query(resource, params).totals());
    return result;
  }

  public CampusRegister.Page page(String resource, Map<String, String> params, boolean lookup) {
    return query(resource, params).page(lookup);
  }

  private CampusRegister<?> query(String resource, Map<String, String> params) {

    return switch (resource) {
      case "premises" ->
          new CampusRegister<AccommodationPremise>(
                  manager, params, AccommodationPremise.class, service::view, "r.code")
              .columns("code", "name", "addressLine", "landlordName")
              .column("active", "case when r.active=true then 'Active' else 'Inactive' end")
              .metric("active", "count(case when r.active=true then 1 end)")
              .lookup("r.active=true", "code", "name", "active");
      case "roomTypes" ->
          new CampusRegister<AccommodationRoomType>(
                  manager, params, AccommodationRoomType.class, service::view, "r.code")
              .columns("code", "name", "defaultCapacity")
              .column("active", "case when r.active=true then 'Active' else 'Inactive' end")
              .lookup("r.active=true", "code", "name", "active");
      case "residenceHalls" ->
          new CampusRegister<ResidenceHall>(
                  manager, params, ResidenceHall.class, service::view, "r.code")
              .columns("code", "name", "residentGenderPolicy", "wardenName")
              .column("premiseCode", "r.premise.code")
              .column("active", "case when r.active=true then 'Active' else 'Inactive' end")
              .metric("active", "count(case when r.active=true then 1 end)")
              .lookup("r.active=true", "code", "name", "active");
      case "rooms" ->
          new CampusRegister<AccommodationRoom>(
                  manager, params, AccommodationRoom.class, service::view, "r.code")
              .columns("code", "floorLabel", "capacity", "conditionStatus", "accessibilityReady")
              .column("residenceHallCode", "r.residenceHall.code")
              .column("roomTypeCode", "r.roomType.code")
              .metric(
                  "totalCapacity",
                  "coalesce(sum(case when r.active=true then r.capacity else 0 end),0)")
              .metric(
                  "availableCapacity",
                  "coalesce(sum(case when r.active=true and r.conditionStatus='AVAILABLE' then"
                      + " r.capacity else 0 end),0)")
              .lookup(
                  "r.active=true and r.conditionStatus='AVAILABLE'",
                  "code",
                  "capacity",
                  "active",
                  "conditionStatus")
              .lookupField("roomTypeId", "r.roomType.id")
              .lookupField("residenceHallCode", "r.residenceHall.code");
      case "applicationPeriods" ->
          new CampusRegister<AccommodationApplicationPeriod>(
                  manager,
                  params,
                  AccommodationApplicationPeriod.class,
                  service::view,
                  "r.applicationsOpenAt desc")
              .columns(
                  "code",
                  "name",
                  "academicPeriodCode",
                  "applicationsOpenAt",
                  "applicationsCloseAt",
                  "occupancyStartsOn",
                  "occupancyEndsOn",
                  "status")
              .period("r.academicPeriodId")
              .lookup(
                  "r.status<>'CLOSED'",
                  "code",
                  "name",
                  "status",
                  "occupancyStartsOn",
                  "occupancyEndsOn")
              .scope("status", "cast(r.status as string)=:status", String::valueOf);

      default -> throw new IllegalArgumentException("Unknown register: " + resource);
    };
  }
}
