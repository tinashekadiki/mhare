package zw.ac.uz.emhare.studentrecords.transfer;

import java.time.Instant;
import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.transfer.domain.model.ProgrammeTransferDecision;

/**
 * @author Tinashe K
 */
public record ProgrammeTransferDecisionSummary(
    UUID id,
    ProgrammeTransferDecision.Stage decisionStage,
    int stageOrder,
    ProgrammeTransferDecision.Status status,
    String requiredCapability,
    UUID decisionByUserId,
    Instant decisionAt,
    String decisionReason,
    String evidenceJson,
    long version) {}
