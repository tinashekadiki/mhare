package zw.ac.uz.emhare.common.persistence;

import jakarta.persistence.EntityManager;
import java.util.function.Supplier;
import org.hibernate.Session;

/** Explicit visibility for authorized, transactional archive reads. @author Tinashe K */
public final class DeletedRecords {
  public static final String FILTER = "excludeDeletedRecords";
  public static final String REGISTER_FILTER = "excludeDeletedRecordsFromLists";

  private DeletedRecords() {}

  public static <T> T include(EntityManager manager, Supplier<T> read) {
    Session session = manager.unwrap(Session.class);
    var enabledFilters =
        java.util.stream.Stream.of(FILTER, REGISTER_FILTER)
            .filter(name -> session.getEnabledFilter(name) != null)
            .toList();
    enabledFilters.forEach(session::disableFilter);
    try {
      return read.get();
    } finally {
      enabledFilters.forEach(session::enableFilter);
    }
  }
}
