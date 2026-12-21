package zw.ac.uz.emhare.assessmentresults.result.infrastructure.persistence;

import zw.ac.uz.emhare.assessmentresults.result.domain.model.GradingScheme;

import zw.ac.uz.emhare.assessmentresults.assessment.domain.model.*;
import zw.ac.uz.emhare.assessmentresults.infrastructure.messaging.model.*;
import zw.ac.uz.emhare.assessmentresults.progression.domain.model.*;
import zw.ac.uz.emhare.assessmentresults.result.*;
import zw.ac.uz.emhare.assessmentresults.result.domain.model.*;
import zw.ac.uz.emhare.assessmentresults.roster.domain.model.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Spring Data persistence adapter. @author Tinashe K */
public interface GradingSchemeRepository extends JpaRepository<GradingScheme, UUID> {
    Optional<GradingScheme> findByIdAndDeletedAtIsNull(UUID id);
    List<GradingScheme> findAllByDeletedAtIsNullOrderByCodeAscSchemeVersionDesc();

    @Query("select coalesce(max(r.schemeVersion),0) from GradingScheme r where lower(r.code)=lower(:code) and r.deletedAt is null")
    int latestVersion(@Param("code") String code);
}
