package zw.ac.uz.emhare.common.persistence;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.envers.AuditReader;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.RevisionType;
import org.hibernate.envers.query.AuditQuery;
import org.hibernate.envers.query.AuditQueryCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * @author Tinashe K
 */
class RecordAuditViewTest {
  private final UUID actor = UUID.randomUUID();
  private final UUID recordId = UUID.randomUUID();
  private final Instant createdAt = Instant.parse("2026-12-10T10:00:00Z");

  @ParameterizedTest
  @ValueSource(strings = {"id", "itemId"})
  void showsChangesForTheSameVersionAndSkipsUnchangedRevisions(String property) {
    EntityManager manager = mock(EntityManager.class);
    AuditReader reader = mock(AuditReader.class);
    AuditQueryCreator queryCreator = mock(AuditQueryCreator.class);
    AuditQuery query = mock(AuditQuery.class);
    when(reader.createQuery()).thenReturn(queryCreator);
    when(queryCreator.forRevisionsOfEntity(TestRecord.class, false, false)).thenReturn(query);
    when(query.add(any())).thenReturn(query);
    when(query.addOrder(any())).thenReturn(query);
    var created = new TestRecord(recordId, "Draft");
    var published = new TestRecord(recordId, "Live");
    var deleted = new TestRecord(recordId, "Live");
    deleted.markDeleted(actor, createdAt.plusSeconds(3));
    var restored = new TestRecord(recordId, "Live");
    restored.markDeleted(actor, createdAt.plusSeconds(3));
    restored.clearDeletionMetadata();
    assertEquals(null, restored.getDeletedByUserId());
    when(query.getResultList())
        .thenReturn(
            List.of(
                revision(created, 0, RevisionType.ADD),
                revision(published, 1, RevisionType.MOD),
                revision(published, 2, RevisionType.MOD),
                revision(deleted, 3, RevisionType.MOD),
                revision(restored, 4, RevisionType.MOD),
                revision(
                    new TestRecord(UUID.randomUUID(), "Unknown earlier state"),
                    4,
                    RevisionType.MOD)));

    try (var factory = mockStatic(AuditReaderFactory.class)) {
      factory.when(() -> AuditReaderFactory.get(manager)).thenReturn(reader);
      var history =
          RecordAuditView.revisions(
              manager,
              TestRecord.class,
              property,
              recordId,
              "Record",
              entry ->
                  List.of(
                      new RecordAuditView.Field("Code", "SET"),
                      new RecordAuditView.Field("Status", entry.status)));
      assertEquals(
          List.of("Record created", "Record updated", "Record deleted", "Record restored"),
          history.stream().map(RecordAuditView.Entry::action).toList());
      assertEquals(
          List.of(new RecordAuditView.Change("Status", "Draft", "Live")),
          history.get(1).changes());
      assertEquals(
          List.of(new RecordAuditView.Change("Deleted at", null, createdAt.plusSeconds(3).toString())),
          history.get(2).changes());
      assertEquals(actor, history.getLast().actor());

      var withHistory = RecordAuditView.of(created, history);
      assertEquals(createdAt.plusSeconds(4), withHistory.updatedAt());
      assertEquals(actor, withHistory.updatedBy());
      assertEquals(history.getLast(), withHistory.entries().getFirst());
      assertEquals(createdAt, RecordAuditView.of(created, List.of(history.getFirst())).updatedAt());
      assertTrue(RecordAuditView.of(created, List.of()).entries().isEmpty());
    }
  }

  @Test
  void preservesAnEmptyValueInChanges() {
    assertEquals(
        List.of(new RecordAuditView.Change("Reason", null, "Reviewed")),
        RecordAuditView.differences(
            List.of(new RecordAuditView.Field("Reason", null)),
            List.of(new RecordAuditView.Field("Reason", "Reviewed"))));
  }

  private Object[] revision(TestRecord record, int seconds, RevisionType type) {
    EmhareRevisionEntity metadata = new EmhareRevisionEntity();
    metadata.setActorUserId(actor);
    metadata.setReason("Reviewed");
    ReflectionTestUtils.setField(
        metadata, "timestamp", createdAt.plusSeconds(seconds).toEpochMilli());
    return new Object[] {record, metadata, type};
  }

  private class TestRecord extends AuditableEntity {
    private final String status;

    TestRecord(UUID id, String status) {
      this.status = status;
      ReflectionTestUtils.setField(this, "id", id);
      ReflectionTestUtils.setField(this, "createdAt", createdAt);
      ReflectionTestUtils.setField(this, "updatedAt", createdAt);
      ReflectionTestUtils.setField(this, "createdByUserId", actor);
    }
  }
}
