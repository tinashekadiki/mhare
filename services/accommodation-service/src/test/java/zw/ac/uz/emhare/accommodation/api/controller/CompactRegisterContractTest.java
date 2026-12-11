package zw.ac.uz.emhare.accommodation.api.controller;

import static org.mockito.Mockito.mock;

import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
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
        "/api/accommodation/compact-records",
        Map.ofEntries(
            Map.entry("accommodation-premises", AccommodationPremise.class),
            Map.entry("accommodation-room-types", AccommodationRoomType.class),
            Map.entry("residence-halls", ResidenceHall.class),
            Map.entry("accommodation-rooms", AccommodationRoom.class),
            Map.entry("accommodation-application-periods", AccommodationApplicationPeriod.class),
            Map.entry("accommodation-applications", AccommodationApplication.class),
            Map.entry("accommodation-waitlist", AccommodationWaitlistEntry.class),
            Map.entry("room-allocations", RoomAllocation.class),
            Map.entry("accommodation-rates", AccommodationRate.class),
            Map.entry("allocation-events", RoomAllocationEvent.class)));
  }
}
