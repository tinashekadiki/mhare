package zw.ac.uz.emhare.common.persistence;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.RevisionType;
import org.hibernate.envers.query.AuditEntity;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Service-owned revision history. Callers explicitly select business fields. @author Tinashe K */
public record RecordAuditView(
    Instant createdAt,
    UUID createdBy,
    Instant updatedAt,
    UUID updatedBy,
    List<Entry> entries,
    String nextCursor) {
  private static final int PAGE_SIZE = 25;

  public record Field(String label, Object value) {}

  public record Change(String field, String previous, String current) {}

  public record Entry(
      Instant occurredAt, UUID actor, String action, String reason, List<Change> changes) {}

  /** Each source returns newest first, limited at the database, including one lookahead row. */
  @FunctionalInterface
  public interface Source {
    List<Entry> read(int offset, int limit);
  }

  private record Candidate(int source, Entry entry) {}

  public static RecordAuditView of(AuditableEntity record, Source... sources) {
    // Shared by compact controllers and dedicated audit endpoints, including non-HTTP service
    // calls.
    String cursor =
        RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
            ? attributes.getRequest().getParameter("auditCursor")
            : null;
    return page(record, cursor, sources);
  }

  static RecordAuditView page(AuditableEntity record, String cursor, Source... sources) {
    int[] offsets =
        cursor == null
            ? new int[sources.length]
            : Arrays.stream(cursor.split(",", -1)).mapToInt(Integer::parseInt).toArray();
    if (offsets.length != sources.length
        || Arrays.stream(offsets)
            .anyMatch(value -> value < 0 || value > Integer.MAX_VALUE - PAGE_SIZE)) {
      throw new IllegalArgumentException("Invalid audit history cursor.");
    }
    // A communication record combines article revisions, publications and workflow events.
    // Only advance each source by the number consumed in this merged window.
    List<Candidate> rows = new ArrayList<>();
    for (int index = 0; index < sources.length; index++) {
      for (var entry : sources[index].read(offsets[index], PAGE_SIZE + 1))
        rows.add(new Candidate(index, entry));
    }
    rows.sort(Comparator.comparing((Candidate row) -> row.entry().occurredAt()).reversed());
    var visible = new ArrayList<Entry>();
    for (var row : rows.subList(0, Math.min(rows.size(), PAGE_SIZE))) {
      offsets[row.source()]++;
      // A revision to a non-displayed field still advances the cursor.
      if (row.entry().action() != null) visible.add(row.entry());
    }
    String next =
        rows.size() <= PAGE_SIZE
            ? null
            : Arrays.stream(offsets).mapToObj(Integer::toString).collect(Collectors.joining(","));
    Entry newest = visible.isEmpty() ? null : visible.getFirst();
    boolean laterRevision = newest != null && newest.occurredAt().isAfter(record.getUpdatedAt());
    return new RecordAuditView(
        record.getCreatedAt(),
        record.getCreatedByUserId(),
        laterRevision ? newest.occurredAt() : record.getUpdatedAt(),
        laterRevision ? newest.actor() : record.getModifiedByUserId(),
        List.copyOf(visible),
        next);
  }

  public static <T extends AuditableEntity> Source revisions(
      EntityManager entityManager,
      Class<T> type,
      String ownedProperty,
      UUID ownerId,
      String recordLabel,
      Function<T, List<Field>> fields) {
    return (offset, limit) -> {
      var reader = AuditReaderFactory.get(entityManager);
      boolean single = "id".equals(ownedProperty);
      var query =
          reader
              .createQuery()
              .forRevisionsOfEntity(type, false, false)
              .add(
                  single
                      ? AuditEntity.id().eq(ownerId)
                      : AuditEntity.property(ownedProperty).eq(ownerId))
              .addOrder(AuditEntity.revisionNumber().desc())
              .addOrder(AuditEntity.id().asc());
      query.setFirstResult(offset);
      query.setMaxResults(limit);
      List<?> revisions = query.getResultList();
      List<Entry> history = new ArrayList<>();
      for (int index = 0; index < revisions.size(); index++) {
        Object[] revision = (Object[]) revisions.get(index);
        var snapshot = type.cast(revision[0]);
        var metadata = (EmhareRevisionEntity) revision[1];
        boolean created = revision[2] == RevisionType.ADD;
        List<Change> changes = List.of();
        if (!created && index < limit - 1) {
          T previous = null;
          for (int earlier = index + 1; earlier < revisions.size(); earlier++) {
            var candidate = type.cast(((Object[]) revisions.get(earlier))[0]);
            if (candidate.getId().equals(snapshot.getId())) {
              previous = candidate;
              break;
            }
          }
          // For multi-record histories a different item's revision may be the lookahead.
          if (previous == null && !single) {
            var prior =
                reader
                    .createQuery()
                    .forRevisionsOfEntity(type, true, false)
                    .add(AuditEntity.property(ownedProperty).eq(ownerId))
                    .add(AuditEntity.id().eq(snapshot.getId()))
                    .add(AuditEntity.revisionNumber().lt(metadata.getId()))
                    .addOrder(AuditEntity.revisionNumber().desc())
                    .setMaxResults(1);
            List<?> results = prior.getResultList();
            if (!results.isEmpty()) previous = type.cast(results.getFirst());
          }
          if (previous != null)
            changes =
                differences(snapshotFields(previous, fields), snapshotFields(snapshot, fields));
        }
        String action = null;
        if (created || !changes.isEmpty()) {
          action =
              recordLabel
                  + (created
                      ? " created"
                      : changes.stream().anyMatch(change -> change.field().equals("Deleted at"))
                          ? (snapshot.isDeleted() ? " deleted" : " restored")
                          : " updated");
        }
        history.add(
            new Entry(
                Instant.ofEpochMilli(metadata.getTimestamp()),
                metadata.getActorUserId(),
                action,
                metadata.getReason(),
                changes));
      }
      return history;
    };
  }

  private static <T extends AuditableEntity> List<Field> snapshotFields(
      T record, Function<T, List<Field>> fields) {
    var result = new ArrayList<>(fields.apply(record));
    result.add(new Field("Deleted at", record.getDeletedAt()));
    return result;
  }

  static List<Change> differences(List<Field> prior, List<Field> current) {
    List<Change> changes = new ArrayList<>();
    for (int index = 0; index < current.size(); index++) {
      Field field = current.get(index);
      Object previous = prior.get(index).value();
      if (!Objects.equals(previous, field.value())) {
        changes.add(
            new Change(
                field.label(),
                Objects.toString(previous, null),
                Objects.toString(field.value(), null)));
      }
    }
    return changes;
  }
}
