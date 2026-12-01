package zw.ac.uz.emhare.finance.clearance.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.finance.clearance.domain.model.StudentFinancialClearancePolicy;

/**
 * @author Tinashe K
 */
public interface StudentFinancialClearancePolicyRepository
    extends JpaRepository<StudentFinancialClearancePolicy, UUID> {
  List<StudentFinancialClearancePolicy> findAllByDeletedAtIsNullOrderByRequestedAtDesc();

  Optional<StudentFinancialClearancePolicy> findByCodeIgnoreCaseAndDeletedAtIsNull(String code);

  List<StudentFinancialClearancePolicy> findAllByStatusAndDeletedAtIsNull(
      StudentFinancialClearancePolicy.Status status);
}
