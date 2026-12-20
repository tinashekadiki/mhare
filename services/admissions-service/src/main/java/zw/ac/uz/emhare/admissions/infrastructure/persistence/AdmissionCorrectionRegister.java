package zw.ac.uz.emhare.admissions.infrastructure.persistence;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionDecisionCorrection;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;

/** Application history and independently permissioned cross-service duties. @author Tinashe K */
@Component
@Transactional(readOnly = true)
public class AdmissionCorrectionRegister {
  private final RegisterReader reader;
  private final JdbcClient database;

  public AdmissionCorrectionRegister(RegisterReader reader, JdbcClient database) {
    this.reader = reader;
    this.database = database;
  }

  public record PendingHandoff(
      UUID id,
      UUID applicationId,
      String applicationNumber,
      String originalStatus,
      String evidence,
      String decisionReason,
      String registryAction) {}

  public record Queue(List<PendingHandoff> items, long totalElements) {}

  public org.springframework.data.domain.Page<AdmissionDecisionCorrection> history(
      UUID caseId, int page, int size, Map<String, String> parameters) {
    return reader.read(
        AdmissionDecisionCorrection.class,
        "from AdmissionDecisionCorrection r where r.applicationId=:caseId",
        Map.of("caseId", caseId),
        Map.of(
            "originalStatus",
            List.of("r.originalStatus"),
            "state",
            List.of("r.state"),
            "evidence",
            List.of("r.evidence"),
            "requestedAt",
            List.of("r.requestedAt", "r.requestedBy"),
            "decidedAt",
            List.of("r.decidedAt", "r.decidedBy"),
            "decisionReason",
            List.of(
                "r.decisionReason",
                "r.registryAction",
                "r.registryReason",
                "r.financeAction",
                "r.financeReason")),
        "r.requestedAt desc",
        parameters,
        RegisterQuery.page(page, size));
  }

  public Queue pending(String state, int page, int size, Map<String, String> parameters) {
    var pagination = RegisterQuery.page(page, size);
    var query =
        RegisterQuery.sql(
            List.of(
                "requestedAt",
                "applicationNumber",
                "originalStatus",
                "evidence",
                "decisionReason",
                "registryAction"),
            parameters);
    String scope =
        """
from (
select c.id report_id, c.application_id, c.requested_at c0,a.application_number c1,c.original_status c2,
c.evidence c3,c.decision_reason c4,c.registry_action c5
from admission_decision_corrections c join applications a on a.id=c.application_id
where c.deleted_at is null and a.deleted_at is null and c.state=?
) cases where true
"""
            + query.where();
    long total =
        database
            .sql("select count(*)" + scope)
            .param(state)
            .params(query.values())
            .query(Long.class)
            .single();
    var items =
        database
            .sql(
                """
select report_id id,application_id,c1 application_number,c2 original_status,c3 evidence,c4 decision_reason,c5 registry_action
"""
                    + scope
                    + query.order()
                    + " limit ? offset ?")
            .param(state)
            .params(query.values())
            .param(size)
            .param(pagination.getOffset())
            .query(PendingHandoff.class)
            .list();
    return new Queue(items, total);
  }
}
