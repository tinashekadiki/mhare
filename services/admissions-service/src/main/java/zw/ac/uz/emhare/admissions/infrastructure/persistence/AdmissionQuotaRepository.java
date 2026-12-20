package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionQuota;

/**
 * @author Tinashe K
 */
public interface AdmissionQuotaRepository extends JpaRepository<AdmissionQuota, UUID> {
  List<AdmissionQuota> findAllByIntakeIdAndDeletedAtIsNullOrderByProgrammeCodeAscQuotaTypeCodeAsc(
      UUID intakeId);

  @Query(
      """
      select quota from AdmissionQuota quota
      where quota.intakeId=:intake and quota.programmeId in :ids
        and quota.quotaTypeCode='GENERAL' and quota.deletedAt is null
      order by quota.programmeCode,quota.id
      """)
  List<AdmissionQuota> generalQuotas(
      @Param("intake") UUID intakeId, @Param("ids") List<UUID> programmeIds);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      select quota from AdmissionQuota quota
      where quota.intakeId=:intake and quota.programmeId in :ids
        and quota.quotaTypeCode='GENERAL' and quota.deletedAt is null
      order by quota.programmeId
      """)
  List<AdmissionQuota> lockGeneralQuotas(
      @Param("intake") UUID intakeId, @Param("ids") List<UUID> programmeIds);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      select quota
      from AdmissionQuota quota
      where quota.intakeId = :intakeId
        and quota.quotaTypeCode = 'GENERAL'
        and quota.deletedAt is null
      order by quota.programmeId
      """)
  List<AdmissionQuota> lockGeneralCapacityByIntakeId(@Param("intakeId") UUID intakeId);
}
