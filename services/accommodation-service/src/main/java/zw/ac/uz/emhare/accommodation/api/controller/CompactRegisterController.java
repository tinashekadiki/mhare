package zw.ac.uz.emhare.accommodation.api.controller;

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
import zw.ac.uz.emhare.accommodation.operations.domain.model.AccommodationApplication;
import zw.ac.uz.emhare.accommodation.operations.domain.model.AccommodationRate;
import zw.ac.uz.emhare.accommodation.operations.domain.model.AccommodationWaitlistEntry;
import zw.ac.uz.emhare.accommodation.operations.domain.model.RoomAllocation;
import zw.ac.uz.emhare.accommodation.operations.domain.model.RoomAllocationEvent;
import zw.ac.uz.emhare.accommodation.setup.domain.model.AccommodationApplicationPeriod;
import zw.ac.uz.emhare.accommodation.setup.domain.model.AccommodationPremise;
import zw.ac.uz.emhare.accommodation.setup.domain.model.AccommodationRoom;
import zw.ac.uz.emhare.accommodation.setup.domain.model.AccommodationRoomType;
import zw.ac.uz.emhare.accommodation.setup.domain.model.ResidenceHall;
import zw.ac.uz.emhare.common.persistence.CompactRecord;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;

/** Details and recorded revisions for the service's administrative registers. @author Tinashe K */
@RestController
@Transactional(readOnly = true)
@RequestMapping("/api/accommodation/compact-records")
public class CompactRegisterController {
  private static final Map<String, CompactRecord> RECORDS =
      Map.ofEntries(
          Map.entry(
              "accommodation-premises",
              CompactRecord.of(
                  AccommodationPremise.class,
                  "Premise",
                  field("Name", AccommodationPremise::getName),
                  field("Code", AccommodationPremise::getCode),
                  field("Suburb", AccommodationPremise::getSuburb),
                  field("Landlord name", AccommodationPremise::getLandlordName),
                  field("Active", AccommodationPremise::isActive))),
          Map.entry(
              "accommodation-room-types",
              CompactRecord.of(
                  AccommodationRoomType.class,
                  "Room type",
                  field("Name", AccommodationRoomType::getName),
                  field("Code", AccommodationRoomType::getCode),
                  field("Description", AccommodationRoomType::getDescription),
                  field("Default capacity", AccommodationRoomType::getDefaultCapacity),
                  field("Active", AccommodationRoomType::isActive))),
          Map.entry(
              "residence-halls",
              CompactRecord.of(
                  ResidenceHall.class,
                  "Residence hall",
                  field("Name", ResidenceHall::getName),
                  field("Code", ResidenceHall::getCode),
                  field("Resident gender policy", ResidenceHall::getResidentGenderPolicy),
                  field("Warden name", ResidenceHall::getWardenName),
                  field("Active", ResidenceHall::isActive))),
          Map.entry(
              "accommodation-rooms",
              CompactRecord.of(
                  AccommodationRoom.class,
                  "Room",
                  field("Code", AccommodationRoom::getCode),
                  field("Floor label", AccommodationRoom::getFloorLabel),
                  field("Capacity", AccommodationRoom::getCapacity),
                  field("Accessibility ready", AccommodationRoom::isAccessibilityReady),
                  field("Condition status", AccommodationRoom::getConditionStatus),
                  field("Active", AccommodationRoom::isActive))),
          Map.entry(
              "accommodation-application-periods",
              CompactRecord.of(
                  AccommodationApplicationPeriod.class,
                  "Accommodation application period",
                  field("Name", AccommodationApplicationPeriod::getName),
                  field("Code", AccommodationApplicationPeriod::getCode),
                  field("Status", AccommodationApplicationPeriod::getStatus),
                  field(
                      "Academic period code",
                      AccommodationApplicationPeriod::getAcademicPeriodCode),
                  field(
                      "Applications open at",
                      AccommodationApplicationPeriod::getApplicationsOpenAt),
                  field(
                      "Applications close at",
                      AccommodationApplicationPeriod::getApplicationsCloseAt),
                  field(
                      "Occupancy starts on", AccommodationApplicationPeriod::getOccupancyStartsOn),
                  field("Occupancy ends on", AccommodationApplicationPeriod::getOccupancyEndsOn),
                  field(
                      "Allocation cutoff at",
                      AccommodationApplicationPeriod::getAllocationCutoffAt),
                  field("Approved at", AccommodationApplicationPeriod::getApprovedAt))),
          Map.entry(
              "accommodation-applications",
              CompactRecord.of(
                  AccommodationApplication.class,
                  "Accommodation application",
                  field("Student number", AccommodationApplication::getStudentNumber),
                  field("Application number", AccommodationApplication::getApplicationNumber),
                  field("Programme name", AccommodationApplication::getProgrammeName),
                  field("Programme code", AccommodationApplication::getProgrammeCode),
                  field("Status", AccommodationApplication::getStatus),
                  field("Student name", AccommodationApplication::getStudentName),
                  field("Gender code", AccommodationApplication::getGenderCode),
                  field("Disability code", AccommodationApplication::getDisabilityCode),
                  field("Country code", AccommodationApplication::getCountryCode),
                  field("Location code", AccommodationApplication::getLocationCode))),
          Map.entry(
              "accommodation-waitlist",
              CompactRecord.of(
                  AccommodationWaitlistEntry.class,
                  "Waitlist entry",
                  field("Status", AccommodationWaitlistEntry::getStatus),
                  field("Waitlist position", AccommodationWaitlistEntry::getWaitlistPosition),
                  field("Priority score", AccommodationWaitlistEntry::getPriorityScore),
                  field("Entered at", AccommodationWaitlistEntry::getEnteredAt),
                  field("Removed at", AccommodationWaitlistEntry::getRemovedAt))),
          Map.entry(
              "room-allocations",
              CompactRecord.of(
                  RoomAllocation.class,
                  "Room allocation",
                  field("Status", RoomAllocation::getStatus),
                  field("Allocation number", RoomAllocation::getAllocationNumber),
                  field("Occupancy starts on", RoomAllocation::getOccupancyStartsOn),
                  field("Occupancy ends on", RoomAllocation::getOccupancyEndsOn),
                  field("Allocated at", RoomAllocation::getAllocatedAt),
                  field("Approved at", RoomAllocation::getApprovedAt),
                  field("Checked in at", RoomAllocation::getCheckedInAt),
                  field("Checked out at", RoomAllocation::getCheckedOutAt),
                  field("Ended at", RoomAllocation::getEndedAt),
                  field("Billing status", RoomAllocation::getBillingStatus))),
          Map.entry(
              "accommodation-rates",
              CompactRecord.of(
                  AccommodationRate.class,
                  "Accommodation rate",
                  field("Status", AccommodationRate::getStatus),
                  field("Rate version", AccommodationRate::getRateVersion),
                  field("Transaction currency code", AccommodationRate::getTransactionCurrencyCode),
                  field(
                      "Indicative transaction amount",
                      AccommodationRate::getIndicativeTransactionAmount),
                  field("Base currency code", AccommodationRate::getBaseCurrencyCode),
                  field("Indicative base amount", AccommodationRate::getIndicativeBaseAmount),
                  field("Rating status", AccommodationRate::getRatingStatus),
                  field("Effective from", AccommodationRate::getEffectiveFrom),
                  field("Effective until", AccommodationRate::getEffectiveUntil),
                  field("Approved at", AccommodationRate::getApprovedAt))),
          Map.entry(
              "allocation-events",
              CompactRecord.of(
                  RoomAllocationEvent.class,
                  "Allocation event",
                  field("Previous status", RoomAllocationEvent::getPreviousStatus),
                  field("New status", RoomAllocationEvent::getNewStatus),
                  field("Event type", RoomAllocationEvent::getEventType),
                  field("Occurred at", RoomAllocationEvent::getOccurredAt))));

  private final EntityManager entityManager;

  public CompactRegisterController(EntityManager entityManager) {
    this.entityManager = entityManager;
  }

  @PreAuthorize("hasAnyAuthority('PERM_ACCOMMODATION_SETUP_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ACCOMMODATION_SETUP_READ"})
  @GetMapping(
      "/{kind:accommodation-premises|accommodation-room-types|residence-halls|accommodation-rooms|accommodation-application-periods}/{id}")
  public CompactRecord.Result readAccommodationPremises(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }

  @PreAuthorize("hasAnyAuthority('PERM_ACCOMMODATION_OPERATION_READ')")
  @DeclaresPermissions(
      existingOnly = true,
      value = {"ACCOMMODATION_OPERATION_READ"})
  @GetMapping(
      "/{kind:accommodation-applications|accommodation-waitlist|room-allocations|accommodation-rates|allocation-events}/{id}")
  public CompactRecord.Result readAccommodationApplications(
      @PathVariable String kind,
      @PathVariable UUID id,
      @RequestParam(defaultValue = "false") boolean audit) {
    return RECORDS.get(kind).read(entityManager, id, audit);
  }
}
