package zw.ac.uz.emhare.coreidentity.rbac;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.coreidentity.api.controller.CoreUserRegisterController;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserStatus;

/**
 * @author Tinashe K
 */
class CoreUserRegisterTest {
  private final RegisterReader reader = mock(RegisterReader.class);
  private final CoreUserRegisterController controller =
      new CoreUserRegisterController(new CoreUserRegister(reader));
  private final UUID id = UUID.randomUUID();

  @Test
  void sendsCombinedClausesToPersistenceAndRetainsTheFilteredTotal() {
    var request =
        Map.of(
            "page",
            "1",
            "size",
            "2",
            "search",
            "reg",
            "sort",
            "displayName",
            "direction",
            "desc",
            "filter.email",
            "uz",
            "id",
            id.toString());
    var page = PageRequest.of(1, 2);
    when(reader.read(
            eq(PlatformUser.class),
            contains("r.id = :id"),
            eq(Map.of("id", id)),
            anyMap(),
            eq("r.displayName"),
            eq(request),
            eq(page)))
        .thenReturn(new PageImpl<>(List.of(), page, 2));
    var result = controller.users(request);
    assertThat(result.totalElements()).isEqualTo(2);
    assertThat(result.items()).isEmpty();
  }

  @Test
  void restrictsPrincipalLookupsAndLimitsContactDataToNotificationSelections() {
    var user =
        new PlatformUser(UUID.randomUUID(), "staff1", "user@example.test", "Registry Officer");
    ReflectionTestUtils.setField(user, "id", id);
    user.updateProfile("Registry Officer", "077000", UserStatus.ACTIVE);
    var request = Map.of("ids", id.toString(), "status", "ACTIVE");
    when(reader.read(
            eq(PlatformUser.class),
            contains("r.status = :status"),
            eq(Map.of("ids", List.of(id), "status", UserStatus.ACTIVE)),
            anyMap(),
            anyString(),
            anyMap(),
            eq(PageRequest.of(0, 25))))
        .thenReturn(new PageImpl<>(List.of(user)));
    assertThat(controller.lookup(request).items().getFirst().phoneNumber()).isNull();
    assertThat(
            controller
                .principals(Map.of("ids", id.toString(), "contact", "true"))
                .items()
                .getFirst()
                .phoneNumber())
        .isNull();
    var notification =
        controller
            .lookup(Map.of("ids", id.toString(), "status", "ACTIVE", "contact", "true"))
            .items()
            .getFirst();
    assertThat(notification.phoneNumber()).isEqualTo("077000");
    assertThat(notification.name()).isEqualTo("user@example.test");
    assertThat(notification.code()).isEqualTo("Registry Officer");
    assertThat(controller.users(request).items().getFirst().id()).isEqualTo(id);
  }

  @Test
  void rejectsInvalidInputBeforeReadingUsers() {
    for (var request :
        List.of(
            Map.of("page", "-1"),
            Map.of("size", "101"),
            Map.of("ids", "x,".repeat(100)),
            Map.of("ids", "bad"),
            Map.of("id", "bad"),
            Map.of("status", "invalid"))) {
      assertThatThrownBy(() -> controller.users(request))
          .isInstanceOf(IllegalArgumentException.class);
    }
    verifyNoInteractions(reader);
  }
}
