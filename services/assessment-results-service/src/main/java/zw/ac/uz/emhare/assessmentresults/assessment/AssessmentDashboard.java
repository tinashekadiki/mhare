package zw.ac.uz.emhare.assessmentresults.assessment;

import jakarta.persistence.EntityManager;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Returns one aggregate row and at most one count per result batch status. No rosters, marks or
 * student decisions are materialised.
 *
 * @author Tinashe K
 */
@Service
public class AssessmentDashboard {
  private static final String TOTALS =
      """
      select
        (select count(*) from assessment_module_offerings
          where deleted_at is null and status = 'ACTIVE'),
        (select count(*) from assessment_schemes s
          join assessment_module_offerings o on o.id = s.module_offering_id
          where s.deleted_at is null and o.deleted_at is null and s.status = 'APPROVED'),
        (select count(*) from module_results r
          join result_batches b on b.id = r.result_batch_id
          where r.deleted_at is null and b.deleted_at is null and b.status = 'PUBLISHED'),
        count(*) filter (where status = 'PUBLISHED'),
        (select count(*) from mark_amendment_requests
          where deleted_at is null and status = 'REQUESTED'),
        count(*) filter (where status in ('CALCULATED', 'REVIEWED', 'APPROVED'))
      from student_overall_decisions where deleted_at is null
      """;
  private static final String BATCH_STATUSES =
      """
      select status, count(*) from result_batches
      where deleted_at is null group by status order by status
      """;
  private final EntityManager manager;

  public AssessmentDashboard(EntityManager manager) {
    this.manager = manager;
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Counts overview() {
    Object[] totals = (Object[]) manager.createNativeQuery(TOTALS).getSingleResult();
    Map<String, Long> statuses = new LinkedHashMap<>();
    for (Object result : manager.createNativeQuery(BATCH_STATUSES).getResultList()) {
      Object[] row = (Object[]) result;
      statuses.put((String) row[0], ((Number) row[1]).longValue());
    }
    return new Counts(
        ((Number) totals[0]).longValue(),
        ((Number) totals[1]).longValue(),
        ((Number) totals[2]).longValue(),
        ((Number) totals[3]).longValue(),
        ((Number) totals[4]).longValue(),
        ((Number) totals[5]).longValue(),
        statuses);
  }

  public record Counts(
      long activeOfferings,
      long approvedSchemes,
      long publishedResults,
      long publishedProgression,
      long requestedAmendments,
      long pendingProgression,
      Map<String, Long> batchStatuses) {}
}
