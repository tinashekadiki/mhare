package zw.ac.uz.emhare.common.messaging;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Immutable Student Records report snapshot sent for document generation. @author Tinashe K */
public record RegistrationReportRequestedEvent(
    UUID eventId,
    int schemaVersion,
    Instant occurredAt,
    UUID reportRequestId,
    String reportType,
    String outputFormat,
    String scopeJson,
    List<String> columns,
    List<Map<String, String>> rows,
    UUID requestedByUserId,
    Instant requestedAt) {
  public static final int CURRENT_SCHEMA_VERSION = 1;
}
