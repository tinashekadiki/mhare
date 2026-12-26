package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.application.*;
import zw.ac.uz.emhare.admissions.domain.model.*;
import zw.ac.uz.emhare.admissions.domain.model.ExamBody;
import zw.ac.uz.emhare.admissions.infrastructure.messaging.model.*;

/**
 * @author Tinashe K
 */
public interface ExamBodyRepository extends JpaRepository<ExamBody, UUID> {
  java.util.Optional<ExamBody> findByCodeIgnoreCase(String code);

  List<ExamBody> findAllByActiveTrueAndDeletedAtIsNullOrderByNameAsc();
}
