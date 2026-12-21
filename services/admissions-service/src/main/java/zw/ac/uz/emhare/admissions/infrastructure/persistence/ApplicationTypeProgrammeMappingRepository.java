package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationType;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeProgrammeMapping;

/**
 * @author Tinashe K
 */
public interface ApplicationTypeProgrammeMappingRepository
    extends JpaRepository<ApplicationTypeProgrammeMapping, UUID> {
  @Query("select distinct t from ApplicationType t join fetch t.programmeRules")
  List<ApplicationType> scopedTypes();

  @Query(
      "select distinct t from ApplicationType t join fetch t.programmeRules where t.active=true and"
          + " t.id=:typeId")
  Optional<ApplicationType> activeScopedType(UUID typeId);

  @Query(
      "select distinct m.applicationType.id from ApplicationTypeProgrammeMapping m where"
          + " m.active=true and m.applicationType.active=true and m.programmeId in :ids")
  List<UUID> openTypeIds(List<UUID> ids);

  @Query(
      "select distinct m.programmeId from ApplicationTypeProgrammeMapping m where m.active=true and"
          + " m.applicationType.active=true and m.applicationType.id=:typeId")
  List<UUID> mappedProgrammeIds(UUID typeId);

  @Query(
      """
      select m from ApplicationTypeProgrammeMapping m join fetch m.applicationType
      where m.active = true and m.programmeId in :programmeIds order by m.applicationType.name, m.id
      """)
  List<ApplicationTypeProgrammeMapping> findActiveMappings(List<UUID> programmeIds);

  List<ApplicationTypeProgrammeMapping>
      findAllByApplicationTypeIdAndActiveTrueAndDeletedAtIsNullOrderByProgrammeCodeAsc(
          UUID applicationTypeId);

  Optional<ApplicationTypeProgrammeMapping>
      findByApplicationTypeIdAndProgrammeIdAndActiveTrueAndDeletedAtIsNull(
          UUID applicationTypeId, UUID programmeId);

  List<ApplicationTypeProgrammeMapping> findAllByApplicationTypeIdAndDeletedAtIsNull(
      UUID applicationTypeId);
}
