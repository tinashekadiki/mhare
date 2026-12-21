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
                revision(restored, 4, RevisionType.MOD),
                revision(deleted, 3, RevisionType.MOD),
                revision(published, 2, RevisionType.MOD),
                revision(published, 1, RevisionType.MOD),
                revision(created, 0, RevisionType.ADD)));

    try (var factory = mockStatic(AuditReaderFactory.class)) {
      factory.when(() -> AuditReaderFactory.get(manager)).thenReturn(reader);
      var source =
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
      var withHistory = RecordAuditView.of(created, source);
      var history = withHistory.entries().reversed();
      assertEquals(
          List.of("Record created", "Record updated", "Record deleted", "Record restored"),
          history.stream().map(RecordAuditView.Entry::action).toList());
      assertEquals(
          List.of(new RecordAuditView.Change("Status", "Draft", "Live")), history.get(1).changes());
      assertEquals(
          List.of(
              new RecordAuditView.Change("Deleted at", null, createdAt.plusSeconds(3).toString())),
          history.get(2).changes());
      assertEquals(actor, history.getLast().actor());

      assertEquals(createdAt.plusSeconds(4), withHistory.updatedAt());
      assertEquals(actor, withHistory.updatedBy());
      assertEquals(history.getLast(), withHistory.entries().getFirst());
      assertEquals(
          createdAt,
          RecordAuditView.of(created, (offset, limit) -> List.of(history.getFirst())).updatedAt());
      assertTrue(RecordAuditView.of(created, (offset, limit) -> List.of()).entries().isEmpty());
    }
  }

  @Test
  void limitsEnversAndKeepsThePreviousValueAcrossPageBoundaries() {
    EntityManager manager = mock(EntityManager.class);
    AuditReader reader = mock(AuditReader.class);
    AuditQueryCreator creator = mock(AuditQueryCreator.class);
    AuditQuery query = mock(AuditQuery.class, RETURNS_SELF);
    when(reader.createQuery()).thenReturn(creator);
    when(creator.forRevisionsOfEntity(TestRecord.class, false, false)).thenReturn(query);
    var rows = new java.util.ArrayList<Object[]>();
    for (int i = 25; i >= 0; i--)
      rows.add(
          revision(
              new TestRecord(recordId, "Value " + i),
              i,
              i == 0 ? RevisionType.ADD : RevisionType.MOD));
    when(query.getResultList()).thenReturn(rows).thenReturn(rows.subList(25, 26));
    try (var factory = mockStatic(AuditReaderFactory.class)) {
      factory.when(() -> AuditReaderFactory.get(manager)).thenReturn(reader);
      var source =
          RecordAuditView.revisions(
              manager,
              TestRecord.class,
              "id",
              recordId,
              "Record",
              r -> List.of(new RecordAuditView.Field("Status", r.status)));
      var record = new TestRecord(recordId, "Current");
      var first = RecordAuditView.of(record, source);
      verify(query).setMaxResults(26);
      assertEquals(25, first.entries().size());
      assertEquals("Value 0", first.entries().getLast().changes().getFirst().previous());
      assertEquals("25", first.nextCursor());
      var next = RecordAuditView.page(record, first.nextCursor(), source);
      verify(query).setFirstResult(25);
      assertEquals("Record created", next.entries().getFirst().action());
      assertNull(next.nextCursor());
    }
  }

  @Test
  void retrievesOneOlderSnapshotPerOwnedRecordWhenAnotherRecordCrossesTheBoundary() {
    EntityManager manager = mock(EntityManager.class);
    AuditReader reader = mock(AuditReader.class);
    AuditQueryCreator creator = mock(AuditQueryCreator.class);
    AuditQuery query = mock(AuditQuery.class, RETURNS_SELF);
    AuditQuery prior = mock(AuditQuery.class, RETURNS_SELF);
    when(reader.createQuery()).thenReturn(creator);
    when(creator.forRevisionsOfEntity(TestRecord.class, false, false)).thenReturn(query);
    when(creator.forRevisionsOfEntity(TestRecord.class, true, false)).thenReturn(prior);
    var record = new TestRecord(recordId, "Published");
    when(query.getResultList())
        .thenReturn(
            List.of(
                revision(record, 5, RevisionType.MOD),
                revision(new TestRecord(UUID.randomUUID(), "Unrelated"), 4, RevisionType.MOD)));
    when(prior.getResultList())
        .thenReturn(List.of(new TestRecord(recordId, "Draft")))
        .thenReturn(List.of());
    try (var factory = mockStatic(AuditReaderFactory.class)) {
      factory.when(() -> AuditReaderFactory.get(manager)).thenReturn(reader);
      var source =
          RecordAuditView.revisions(
              manager,
              TestRecord.class,
              "itemId",
              UUID.randomUUID(),
              "Article",
              r -> List.of(new RecordAuditView.Field("Status", r.status)));
      var result = RecordAuditView.of(record, source);
      verify(prior, times(2)).setMaxResults(1);
      assertEquals(1, result.entries().size());
      assertEquals("Draft", result.entries().getFirst().changes().getFirst().previous());
    }
  }

  @Test
  void mergesScopedSourcesAndRejectsInvalidCursors() {
    var record = new TestRecord(recordId, "Live");
    RecordAuditView.Source source =
        (offset, limit) ->
            java.util.stream.IntStream.range(offset, 16)
                .limit(limit)
                .mapToObj(
                    i ->
                        new RecordAuditView.Entry(
                            createdAt.plusSeconds(20 - i), actor, "Action " + i, null, List.of()))
                .toList();
    var first = RecordAuditView.of(record, source, source);
    assertEquals("13,12", first.nextCursor());
    var next = RecordAuditView.page(record, first.nextCursor(), source, source);
    assertEquals(7, next.entries().size());
    assertNull(next.nextCursor());
    for (var cursor : List.of("-1", "0,1", "bad", "2147483647"))
      assertThrows(
          IllegalArgumentException.class, () -> RecordAuditView.page(record, cursor, source));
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
