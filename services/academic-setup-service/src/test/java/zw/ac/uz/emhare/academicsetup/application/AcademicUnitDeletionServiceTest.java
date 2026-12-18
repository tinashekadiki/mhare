package zw.ac.uz.emhare.academicsetup.application;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.AcademicModuleRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.AcademicUnitRepository;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.ProgrammeRepository;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

/**
 * @author Tinashe K
 */
class AcademicUnitDeletionServiceTest {
  @Test
  void rejectsAChildAddedDuringLockAcquisition() {
    var units = mock(AcademicUnitRepository.class);
    var programmes = mock(ProgrammeRepository.class);
    var modules = mock(AcademicModuleRepository.class);
    var users = mock(EmhareCurrentUserResolver.class);
    var service =
        new AcademicUnitDeletionService(
            units,
            programmes,
            modules,
            users,
            Clock.systemUTC(),
            mock(zw.ac.uz.emhare.academicsetup.integration.AcademicUnitUsageClient.class));
    UUID root = UUID.randomUUID();
    UUID child = UUID.randomUUID();
    when(units.findCurrentBranchIds(root)).thenReturn(List.of(root), List.of(root, child));

    assertThrows(IllegalStateException.class, () -> service.delete(root, "old"));
    verifyNoInteractions(programmes, modules, users);
  }
}
