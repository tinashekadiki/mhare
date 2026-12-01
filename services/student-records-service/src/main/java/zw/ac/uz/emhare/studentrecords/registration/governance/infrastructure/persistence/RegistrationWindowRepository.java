package zw.ac.uz.emhare.studentrecords.registration.governance.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowStatus;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;

/**
 * @author Tinashe K
 */
public interface RegistrationWindowRepository extends JpaRepository<RegistrationWindow, UUID> {
  boolean existsByCodeIgnoreCaseAndDeletedAtIsNull(String code);

  Optional<RegistrationWindow> findByIdAndDeletedAtIsNull(UUID id);

  List<RegistrationWindow>
      findAllByAcademicPeriodIdAndWindowTypeAndStatusAndDeletedAtIsNullOrderByOpensAtAsc(
          UUID academicPeriodId,
          RegistrationWindowType windowType,
          RegistrationWindowStatus status);

  Page<RegistrationWindow> findAllByDeletedAtIsNullOrderByOpensAtDesc(Pageable pageable);
}
