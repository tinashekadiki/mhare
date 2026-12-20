package zw.ac.uz.emhare.communications.content.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.communications.content.domain.model.CommunicationItem;

/** Stable Communications item persistence. @author Tinashe K */
public interface CommunicationItemRepository extends JpaRepository<CommunicationItem, UUID> {

  Optional<CommunicationItem> findBySlugIgnoreCase(String slug);

  boolean existsBySlugIgnoreCase(String slug);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select item from CommunicationItem item where item.id = :id")
  Optional<CommunicationItem> findByIdForPublication(@Param("id") UUID id);
}
