package zw.ac.uz.emhare.studentrecords.registration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import zw.ac.uz.emhare.studentrecords.registration.api.controller.RegistrationChangeLookupController;
import zw.ac.uz.emhare.studentrecords.registration.infrastructure.persistence.RegistrationChangeLookupRepository;

/**
 * @author Tinashe K
 */
class RegistrationChangeLookupControllerTest {
  private final RegistrationChangeLookupRepository repository =
      mock(RegistrationChangeLookupRepository.class);
  private final RegistrationChangeLookupController controller =
      new RegistrationChangeLookupController(repository);

  @Test
  void restrictsTheDatabaseQueryAndKeepsItsTotal() {
    var record = mock(RegistrationChangeLookupRepository.RegistrationOption.class);
    var page = PageRequest.of(1, 25);
    when(repository.confirmed("%reg!_1!%%", false, List.of(), page))
        .thenReturn(new PageImpl<>(List.of(record), page, 26));
    var result = controller.confirmed(" REG_1% ", null, 1, 25);
    assertEquals(List.of(record), result.items());
    assertEquals(26, result.totalElements());
  }

  @Test
  void scopesEnrolmentAndModuleHydration() {
    var id = UUID.randomUUID();
    var option = mock(RegistrationChangeLookupRepository.EnrolmentOption.class);
    when(repository.active("%%", true, List.of(id), PageRequest.of(0, 1)))
        .thenReturn(new PageImpl<>(List.of(option)));
    assertEquals(List.of(option), controller.active("", List.of(id), 0, 1).items());
    var modules = List.of(UUID.randomUUID());
    when(repository.moduleIds(id)).thenReturn(modules);
    assertEquals(modules, controller.moduleIds(id));
  }

  @Test
  void rejectsExcessivePageAndSelectionBeforeReading() {
    assertThrows(IllegalArgumentException.class, () -> controller.active("", null, 0, 101));
    assertThrows(
        IllegalArgumentException.class,
        () -> controller.confirmed("", Collections.nCopies(101, UUID.randomUUID()), 0, 25));
    verifyNoInteractions(repository);
  }
}
