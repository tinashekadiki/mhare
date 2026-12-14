package zw.ac.uz.emhare.common.persistence;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.RevisionType;
import org.hibernate.envers.query.AuditEntity;

/** Service-owned revision history. Callers explicitly select business fields. @author Tinashe K */
public record RecordAuditView(
    Instant createdAt, UUID createdBy, Instant updatedAt, UUID updatedBy, List<Entry> entries) {

  public record Field(String label, Object value) {}

  public record Change(String field, String previous, String current) {}

  public record Entry(
      Instant occurredAt, UUID actor, String action, String reason, List<Change> changes) {}

  public static RecordAuditView of(AuditableEntity record, List<Entry> history) {
    List<Entry> ordered =
        history.stream().sorted(Comparator.comparing(Entry::occurredAt).reversed()).toList();
    Entry newest = ordered.isEmpty() ? null : ordered.getFirst();
    boolean laterRevision = newest != null && newest.occurredAt().isAfter(record.getUpdatedAt());
    return new RecordAuditView(
        record.getCreatedAt(),
        record.getCreatedByUserId(),
        laterRevision ? newest.occurredAt() : record.getUpdatedAt(),
        laterRevision ? newest.actor() : record.getModifiedByUserId(),
        ordered);
  }

  public static <T extends AuditableEntity> List<Entry> revisions(
      EntityManager entityManager,
      Class<T> type,
      String ownedProperty,
      UUID ownerId,
      String recordLabel,
      Function<T, List<Field>> fields) {
    List<?> revisions =
        AuditReaderFactory.get(entityManager)
            .createQuery()
            .forRevisionsOfEntity(type, false, false)
            .add(
                "id".equals(ownedProperty)
                    ? AuditEntity.id().eq(ownerId)
                    : AuditEntity.property(ownedProperty).eq(ownerId))
            .addOrder(AuditEntity.revisionNumber().asc())
            .getResultList();
    Map<UUID, List<Field>> previous = new HashMap<>();
    List<Entry> history = new ArrayList<>();
    for (Object row : revisions) {
      Object[] revision = (Object[]) row;
      T snapshot = type.cast(revision[0]);
      EmhareRevisionEntity metadata = (EmhareRevisionEntity) revision[1];
      boolean created = revision[2] == RevisionType.ADD;
      List<Field> current = new ArrayList<>(fields.apply(snapshot));
      current.add(new Field("Deleted at", snapshot.getDeletedAt()));
      List<Field> prior = previous.put(snapshot.getId(), current);
      List<Change> changes = prior == null ? List.of() : differences(prior, current);
      if (created || !changes.isEmpty()) {
        history.add(
            new Entry(
                Instant.ofEpochMilli(metadata.getTimestamp()),
                metadata.getActorUserId(),
                recordLabel
                    + (created
                        ? " created"
                        : changes.stream().anyMatch(change -> change.field().equals("Deleted at"))
                                && snapshot.isDeleted()
                            ? " deleted"
                            : " updated"),
                metadata.getReason(),
                changes));
      }
    }
    return history;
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
