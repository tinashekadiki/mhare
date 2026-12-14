package zw.ac.uz.emhare.common.persistence;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.Filter;
import org.hibernate.Session;
import org.hibernate.envers.AuditReader;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.query.AuditQuery;
import org.hibernate.envers.query.AuditQueryCreator;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

/**
 * @author Tinashe K
 */
class CompactRecordTest {
  private final EntityManager manager = mock(EntityManager.class);
  private final UUID id = UUID.randomUUID();
  private final CompactRecord definition =
      CompactRecord.of(
          Sample.class,
          "Academic year",
          CompactRecord.field("Name", Sample::name),
          CompactRecord.field("Code", Sample::code),
          CompactRecord.field("Notes", Sample::notes));

  @Test
  void displaysOnlyTheExplicitProjection() {
    when(manager.find(Sample.class, id)).thenReturn(new Sample("Academic year 2027", "2027"));
    var result = definition.read(manager, id, false);

    assertEquals("Academic year 2027", result.details().title());
    assertEquals("2027", result.details().reference());
    assertEquals(3, result.details().facts().size());
    assertNull(result.details().facts().getLast().value());
    assertNull(result.audit());
    verify(manager).find(Sample.class, id);
    verifyNoMoreInteractions(manager);
  }

  @Test
  void handlesMissingOptionalLabelsAndUnavailableRecords() {
    assertThrows(ResponseStatusException.class, () -> definition.read(manager, id, false));

    var sample = new Sample(" ", null);
    when(manager.find(Sample.class, id)).thenReturn(sample);
    var result = definition.read(manager, id, false);
    assertEquals("Academic year", result.details().title());
    assertEquals(id.toString(), result.details().reference());

    ReflectionTestUtils.setField(sample, "deletedAt", Instant.now());
    assertThrows(ResponseStatusException.class, () -> definition.read(manager, id, true));
  }

  @Test
  void explicitlyReadsADeletedRecordAndRestoresTheSessionFilterAfterFailure() {
    Session session = mock(Session.class);
    when(manager.unwrap(Session.class)).thenReturn(session);
    when(session.getEnabledFilter(DeletedRecords.FILTER)).thenReturn(mock(Filter.class));
    Sample deleted = new Sample("Historical year", "2027");
    deleted.markDeleted(UUID.randomUUID());
    when(manager.find(Sample.class, id)).thenReturn(deleted).thenThrow(IllegalStateException.class);

    assertTrue(definition.read(manager, id, false, true).details().deleted());
    assertThrows(IllegalStateException.class, () -> definition.read(manager, id, false, true));
    verify(session, times(2)).disableFilter(DeletedRecords.FILTER);
    verify(session, times(2)).enableFilter(DeletedRecords.FILTER);
    verify(session, never()).enableFilter(DeletedRecords.REGISTER_FILTER);
  }

  @Test
  void returnsAuditMetadataEvenWhenAnImportedRecordHasNoRevisions() {
    Instant created = Instant.parse("2026-12-11T08:00:00Z");
    var sample = new Sample("Imported year", "2027");
    ReflectionTestUtils.setField(sample, "createdAt", created);
    ReflectionTestUtils.setField(sample, "updatedAt", created);
    when(manager.find(Sample.class, id)).thenReturn(sample);
    AuditReader reader = mock(AuditReader.class);
    AuditQueryCreator queries = mock(AuditQueryCreator.class);
    AuditQuery query = mock(AuditQuery.class);
    when(reader.createQuery()).thenReturn(queries);
    when(queries.forRevisionsOfEntity(Sample.class, false, false)).thenReturn(query);
    when(query.add(any())).thenReturn(query);
    when(query.addOrder(any())).thenReturn(query);
    when(query.getResultList()).thenReturn(List.of());

    try (var factory = mockStatic(AuditReaderFactory.class)) {
      factory.when(() -> AuditReaderFactory.get(manager)).thenReturn(reader);
      var result = definition.read(manager, id, true);
      assertEquals(created, result.audit().createdAt());
      assertEquals(created, result.audit().updatedAt());
      assertTrue(result.audit().entries().isEmpty());
    }
  }

  private static class Sample extends AuditableEntity {
    private final String name;
    private final String code;

    Sample(String name, String code) {
      this.name = name;
      this.code = code;
    }

    String name() {
      return name;
    }

    String code() {
      return code;
    }

    String notes() {
      return null;
    }
  }
}
