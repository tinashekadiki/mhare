package zw.ac.uz.emhare.testsupport.registers;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.UUID;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;
import zw.ac.uz.emhare.common.web.EmhareApiExceptionHandler;

/**
 * Exercises the HTTP route and response contract against the service's record projections. @author
 * Tinashe K
 */
public final class CompactRegisterContract {
  private CompactRegisterContract() {}

  public static void verify(
      Object controller,
      EntityManager records,
      String endpoint,
      Map<String, Class<? extends AuditableEntity>> recordTypes)
      throws Exception {
    var mvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new EmhareApiExceptionHandler())
            .build();
    for (var entry : recordTypes.entrySet()) {
      UUID id = UUID.randomUUID();
      stubRecord(records, entry.getValue(), id);
      mvc.perform(get(endpoint + "/" + entry.getKey() + "/" + id))
          .andExpect(handler().handlerType(controller.getClass()))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.details.title").isNotEmpty())
          .andExpect(jsonPath("$.details.facts[0].label").isNotEmpty())
          .andExpect(jsonPath("$.audit").doesNotExist());
      org.mockito.Mockito.verify(records).find(entry.getValue(), id);
    }

    String knownKind = recordTypes.keySet().iterator().next();
    mvc.perform(get(endpoint + "/" + knownKind + "/" + UUID.randomUUID()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.detail").value("Record unavailable"));
  }

  private static <T extends AuditableEntity> void stubRecord(
      EntityManager records, Class<T> type, UUID id) {
    T record = mock(type, RETURNS_DEEP_STUBS);
    when(record.getDeletedAt()).thenReturn(null);
    when(records.find(type, id)).thenReturn(record);
  }
}
