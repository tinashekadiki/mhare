package zw.ac.uz.emhare.finance.student.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.finance.billing.domain.model.*;
import zw.ac.uz.emhare.finance.catalogue.domain.model.*;
import zw.ac.uz.emhare.finance.collections.domain.model.*;
import zw.ac.uz.emhare.finance.infrastructure.messaging.model.*;
import zw.ac.uz.emhare.finance.payment.domain.model.*;
import zw.ac.uz.emhare.finance.payment.provider.infrastructure.persistence.model.*;
import zw.ac.uz.emhare.finance.student.*;
import zw.ac.uz.emhare.finance.student.domain.model.*;
import zw.ac.uz.emhare.finance.student.domain.model.StudentFinanceAccount;

/**
 * @author Tinashe K
 */
public interface StudentFinanceAccountRepository
    extends JpaRepository<StudentFinanceAccount, UUID> {
  Optional<StudentFinanceAccount> findByStudentIdAndDeletedAtIsNull(UUID studentId);

  Optional<StudentFinanceAccount> findByIdAndDeletedAtIsNull(UUID id);
}
