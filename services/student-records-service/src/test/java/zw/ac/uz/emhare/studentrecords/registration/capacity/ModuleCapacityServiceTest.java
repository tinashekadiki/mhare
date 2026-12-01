package zw.ac.uz.emhare.studentrecords.registration.capacity;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.studentrecords.registration.capacity.domain.model.*;
import zw.ac.uz.emhare.studentrecords.registration.capacity.infrastructure.persistence.*;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.*;

/**
 * @author Tinashe K
 */
class ModuleCapacityServiceTest {
  @Test
  void locksProjectionAndFailsClosedAtConfiguredCapacity() {
    var projections = mock(ModuleCapacityProjectionRepository.class);
    var allocations = mock(ModuleCapacityAllocationRepository.class);
    UUID period = UUID.randomUUID(), curriculum = UUID.randomUUID();
    ModuleCapacityProjection projection = mock(ModuleCapacityProjection.class);
    when(projection.getId()).thenReturn(UUID.randomUUID());
    when(projection.getCapacityLimit()).thenReturn(2);
    when(projections.lockForAllocation(period, curriculum)).thenReturn(Optional.of(projection));
    when(allocations.countByProjectionIdAndStatusInAndDeletedAtIsNull(
            eq(projection.getId()), anyCollection()))
        .thenReturn(2L);
    RegistrationSession session = mock(RegistrationSession.class);
    when(session.getAcademicPeriodId()).thenReturn(period);
    RegistrationModule module = mock(RegistrationModule.class);
    when(module.getCurriculumModuleId()).thenReturn(curriculum);
    when(module.getModuleCode()).thenReturn("CSC101");
    ModuleCapacityService service =
        new ModuleCapacityService(
            projections, allocations, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
    var error =
        assertThrows(IllegalStateException.class, () -> service.reserve(session, List.of(module)));
    assertTrue(error.getMessage().contains("CSC101"));
    verify(allocations, never()).save(any());
  }
}
