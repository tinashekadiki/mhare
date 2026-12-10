package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.domain.model.IntakeChoiceChangeWindow;

public interface IntakeChoiceChangeWindowRepository
    extends JpaRepository<IntakeChoiceChangeWindow, UUID> {
  Optional<IntakeChoiceChangeWindow> findByIntakeId(UUID id);
}
