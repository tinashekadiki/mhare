package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;

/**
 * @author Tinashe K
 */
public interface ApplicationTypeRepository extends JpaRepository<ApplicationType, UUID> {

  List<ApplicationType> findAllByDeletedAtIsNullOrderByNameAsc();

  @Query(
      value = "select exists(select 1 from application_types where upper(code) = upper(:code))",
      nativeQuery = true)
  boolean codeReserved(String code);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select t from ApplicationType t where t.id=:id")
  Optional<ApplicationType> lockForRetirement(UUID id);

  @Query(
      value =
          "select t.id from application_types t where t.id in (:ids) and exists (select 1 from"
              + " application_type_usage u where u.application_type_id=t.id)",
      nativeQuery = true)
  Set<UUID> referencedIds(Collection<UUID> ids);
}
