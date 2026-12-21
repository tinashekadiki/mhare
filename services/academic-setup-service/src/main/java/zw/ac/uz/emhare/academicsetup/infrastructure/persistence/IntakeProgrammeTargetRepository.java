package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import zw.ac.uz.emhare.academicsetup.domain.model.*;
import zw.ac.uz.emhare.academicsetup.domain.model.IntakeProgrammeTarget;

/**
 * @author Tinashe K
 */
public interface IntakeProgrammeTargetRepository
    extends JpaRepository<IntakeProgrammeTarget, UUID> {

  // Preserve explicitly configured eligibility even when a target programme is deleted.
  @Query(
      value =
          """
            select programme_id from intake_programme_targets
            where intake_id = :intakeId and deleted_at is null
            """,
      nativeQuery = true)
  List<UUID> findConfiguredProgrammeIds(UUID intakeId);

  @Query(
      """
            select target
            from IntakeProgrammeTarget target
            join fetch target.programme programme
            join fetch programme.programmeType programmeType
            where target.intake.id = :intakeId
            order by programme.code
            """)
  List<IntakeProgrammeTarget> findAllByIntakeIdWithProgrammes(UUID intakeId);

  @Query(
      """
            select target
            from IntakeProgrammeTarget target
            join fetch target.programme programme
            join fetch programme.programmeType programmeType
            order by target.intake.id, programme.code
            """)
  List<IntakeProgrammeTarget> findAllWithProgrammes();
}
