package zw.ac.uz.emhare.common.persistence;

import jakarta.persistence.EntityManager;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * A fixed, service-owned projection of an audited register record. Define the title and reference
 * as the first two displayed fields.
 *
 * @author Tinashe K
 */
public interface CompactRecord {
  default Result read(EntityManager manager, UUID id, boolean includeAudit) {
    return read(manager, id, includeAudit, false);
  }

  Result read(EntityManager manager, UUID id, boolean includeAudit, boolean includeDeleted);

  record Field<T>(String label, Function<T, ?> getter) {}

  record Fact(String label, String value) {}

  record Details(String title, String reference, List<Fact> facts, boolean deleted) {}

  record Result(Details details, RecordAuditView audit, Map<String, String> actionFacts) {
    public Result(Details details, RecordAuditView audit) {
      this(details, audit, Map.of());
    }

    public Result withActionFacts(Map<String, String> facts) {
      return new Result(details, audit, facts);
    }
  }

  static <T extends AuditableEntity> Field<T> field(String label, Function<T, ?> getter) {
    return new Field<>(label, getter);
  }

  @SafeVarargs
  static <T extends AuditableEntity> CompactRecord of(
      Class<T> type,
      String label,
      Field<T> title,
      Field<T> reference,
      Field<T>... additionalFields) {
    var fields =
        java.util.stream.Stream.concat(
                java.util.stream.Stream.of(title, reference), Arrays.stream(additionalFields))
            .toList();
    Function<T, List<RecordAuditView.Field>> snapshot =
        record ->
            fields.stream()
                .map(
                    field -> new RecordAuditView.Field(field.label(), field.getter().apply(record)))
                .toList();

    return (manager, id, includeAudit, includeDeleted) -> {
      T record =
          includeDeleted
              ? DeletedRecords.include(manager, () -> manager.find(type, id))
              : manager.find(type, id);
      if (record == null || (record.isDeleted() && !includeDeleted)) {
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Record unavailable");
      }
      var facts =
          snapshot.apply(record).stream()
              .map(
                  field ->
                      new Fact(
                          record.isDeleted() && field.label().equals("Status")
                              ? "Status before deletion"
                              : field.label(),
                          Objects.toString(field.value(), null)))
              .toList();
      var details =
          new Details(
              display(facts.getFirst().value(), label),
              display(facts.get(1).value(), id.toString()),
              facts,
              record.isDeleted());
      var audit =
          includeAudit
              ? RecordAuditView.of(
                  record, RecordAuditView.revisions(manager, type, "id", id, label, snapshot))
              : null;
      return new Result(details, audit);
    };
  }

  private static String display(String value, String fallback) {
    return value == null || value.isBlank() ? fallback : value;
  }
}
