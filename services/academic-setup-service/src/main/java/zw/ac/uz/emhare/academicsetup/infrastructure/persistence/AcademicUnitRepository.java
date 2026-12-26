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

  boolean existsByCodeIgnoreCaseAndIdNot(String code, UUID id);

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

  // Deliberately include archived relationships, which the register filters hide.
  @Query(
      value =
          """
          select exists(select 1 from academic_units where parent_id = :id)
              or exists(select 1 from programmes where owning_academic_unit_id = :id)
              or exists(select 1 from modules where owning_academic_unit_id = :id)
          """,
      nativeQuery = true)
  boolean hasRelatedRecords(UUID id);

  @Query(
      value = "select * from academic_units where id = :id and deleted_at is not null for update",
      nativeQuery = true)
  Optional<AcademicUnit> lockDeleted(UUID id);

  default AcademicUnit requireDeleted(UUID id, long expectedVersion) {
    AcademicUnit unit =
        lockDeleted(id)
            .orElseThrow(
                () -> new IllegalArgumentException("Deleted academic unit was not found."));
    if (unit.getVersion() != expectedVersion) {
      throw new IllegalStateException("Academic unit changed. Refresh before retrying.");
    }
    return unit;
  }

  boolean existsByParentId(UUID parentId);
}
