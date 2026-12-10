package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import zw.ac.uz.emhare.admissions.application.ProgrammeCapacityOccupancy;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationProgrammeChoice;

/**
 * @author Tinashe K
 */
public interface ApplicationProgrammeChoiceRepository
    extends JpaRepository<ApplicationProgrammeChoice, UUID> {
  List<ApplicationProgrammeChoice> findAllByApplicationIdOrderByChoiceRankAsc(UUID applicationId);

  List<ApplicationProgrammeChoice> findAllByOwningAcademicUnitId(UUID owningAcademicUnitId);

  @Query(
      """
            select new zw.ac.uz.emhare.admissions.application.ProgrammeCapacityOccupancy(
                choice.programmeId, count(choice))
            from ApplicationProgrammeChoice choice
            where choice.application.intakeId = :intakeId
              and choice.application.status <> zw.ac.uz.emhare.admissions.domain.model.ApplicationStatus.WITHDRAWN
              and choice.choiceStatus in (
                zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceStatus.UNDER_ACADEMIC_REVIEW,
                zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceStatus.ADMITTED,
                zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceStatus.OFFERED,
                zw.ac.uz.emhare.admissions.domain.model.ProgrammeChoiceStatus.CONVERTED)
              and choice.deletedAt is null
            group by choice.programmeId
            """)
  List<ProgrammeCapacityOccupancy> findCapacityOccupancyByIntakeId(UUID intakeId);

  @Query(
      value =
          """
            select count(*) from application_programme_entry_option_selections selection
            join application_programme_choices choice on choice.id = selection.programme_choice_id
            where choice.application_id = :applicationId
              and choice.deleted_at is null and selection.deleted_at is null
            """,
      nativeQuery = true)
  long countEntryOptionSelections(UUID applicationId);
}
