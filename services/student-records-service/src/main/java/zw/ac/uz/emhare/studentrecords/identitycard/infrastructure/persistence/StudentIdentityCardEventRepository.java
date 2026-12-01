package zw.ac.uz.emhare.studentrecords.identitycard.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCardEvent;

/**
 * @author Tinashe K
 */
public interface StudentIdentityCardEventRepository
    extends JpaRepository<StudentIdentityCardEvent, UUID> {}
