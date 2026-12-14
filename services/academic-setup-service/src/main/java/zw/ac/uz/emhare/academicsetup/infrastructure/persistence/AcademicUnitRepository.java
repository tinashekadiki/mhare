package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import zw.ac.uz.emhare.academicsetup.domain.model.AcademicUnit;

/**
 * @author Tinashe K
 */
public interface AcademicUnitRepository extends JpaRepository<AcademicUnit, UUID> {
  List<AcademicUnit> findAllByOrderByNameAsc();

  List<AcademicUnit> findAllByDeletedAtIsNotNullOrderByNameAsc();

  @Query(
      value = "select exists(select 1 from academic_units where lower(code) = lower(:code))",
      nativeQuery = true)
  boolean existsByCodeIgnoreCase(String code);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  Optional<AcademicUnit> findByIdAndDeletedAtIsNull(UUID id);

  @Query(
      value =
          """
          with recursive branch(id) as (
            select id from academic_units where id = :rootId and deleted_at is null
            union
            select child.id from academic_units child join branch on child.parent_id = branch.id
            where child.deleted_at is null
          )
          select id from branch order by id
          """,
      nativeQuery = true)
  List<UUID> findCurrentBranchIds(UUID rootId);

  List<AcademicUnit> findAllByIdInAndDeletedAtIsNullOrderById(List<UUID> ids);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select unit from AcademicUnit unit where unit.id in :ids and unit.deletedAt is null order by"
          + " unit.id")
  List<AcademicUnit> lockCurrentBranch(List<UUID> ids);

  boolean existsByAcademicUnitTypeId(UUID academicUnitTypeId);

  boolean existsByParentId(UUID parentId);
}
