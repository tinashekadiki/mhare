package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.academicsetup.domain.model.IntakeProgrammeOfferDates;

/**
 * @author Tinashe K
 */
public interface IntakeProgrammeOfferDatesRepository
    extends JpaRepository<IntakeProgrammeOfferDates, UUID> {
  List<IntakeProgrammeOfferDates> findAllByIntakeIdOrderByProgrammeId(UUID intakeId);

  Optional<IntakeProgrammeOfferDates> findByIntakeIdAndProgrammeId(UUID intakeId, UUID programmeId);
}
