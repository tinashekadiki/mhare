package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.Query;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeProgrammeMapping;

/** @author Tinashe K */
public interface ApplicationTypeProgrammeMappingRepository extends JpaRepository<ApplicationTypeProgrammeMapping, UUID> {
    @Query("""
        select m from ApplicationTypeProgrammeMapping m join fetch m.applicationType
        where m.active = true and m.programmeId in :programmeIds order by m.applicationType.name, m.id
        """)
    List<ApplicationTypeProgrammeMapping> findActiveMappings(List<UUID> programmeIds);

    List<ApplicationTypeProgrammeMapping> findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderByProgrammeCodeAsc(
            UUID applicationTypeId);
    Optional<ApplicationTypeProgrammeMapping> findByApplicationTypeIdAndProgrammeIdAndActiveTrueAndDeletedAtIsNull(
            UUID applicationTypeId, UUID programmeId);
    List<ApplicationTypeProgrammeMapping> findAllByApplicationTypeIdAndDeletedAtIsNull(UUID applicationTypeId);
}
