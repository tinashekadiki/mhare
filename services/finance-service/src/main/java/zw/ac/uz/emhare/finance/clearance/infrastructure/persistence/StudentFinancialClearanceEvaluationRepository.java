package zw.ac.uz.emhare.finance.clearance.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.finance.clearance.domain.model.StudentFinancialClearanceEvaluation;

/**
 * @author Tinashe K
 */
public interface StudentFinancialClearanceEvaluationRepository
    extends JpaRepository<StudentFinancialClearanceEvaluation, UUID> {
  Optional<StudentFinancialClearanceEvaluation> findByRequestEventIdAndDeletedAtIsNull(
      UUID requestEventId);
}
