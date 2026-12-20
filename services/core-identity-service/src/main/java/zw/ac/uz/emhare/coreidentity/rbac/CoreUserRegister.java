package zw.ac.uz.emhare.coreidentity.rbac;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.coreidentity.CoreRegisterPage;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.UserStatus;

/**
 * Scoped directory queries. Contact numbers only accompany an explicit contact lookup.
 *
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class CoreUserRegister {
  private static final Map<String, List<String>> IDENTITY =
      Map.of(
          "username",
          List.of("r.username"),
          "displayName",
          List.of("r.displayName"),
          "email",
          List.of("r.email"));
  private final RegisterReader reader;

  public CoreUserRegister(RegisterReader reader) {
    this.reader = reader;
  }

  public CoreRegisterPage<CoreUserSummary> users(Map<String, String> params) {
    var columns = new HashMap<>(IDENTITY);
    columns.put("phoneNumber", List.of("r.phoneNumber"));
    columns.put("status", List.of("r.status"));
    columns.put("lastLoginAt", List.of("r.lastLoginAt"));
    var page = read(params, columns);
    return CoreRegisterPage.from(page, CoreUserSummary::from);
  }

  public CoreRegisterPage<UserChoice> lookup(Map<String, String> params, boolean principals) {
    var scoped = new HashMap<>(params);
    if (principals) scoped.put("status", "ACTIVE");
    var page = read(scoped, IDENTITY);
    boolean contact = !principals && "true".equals(params.get("contact"));
    return CoreRegisterPage.from(
        page,
        user ->
            new UserChoice(
                user.getId(),
                user.getDisplayName(),
                user.getEmail(),
                user.getUsername(),
                contact ? user.getPhoneNumber() : null));
  }

  private Page<PlatformUser> read(Map<String, String> params, Map<String, List<String>> columns) {
    var page = CoreRegisterPage.request(params);
    var bindings = new HashMap<String, Object>();
    var scope = new StringBuilder("from PlatformUser r where r.deletedAt is null");
    if (params.containsKey("status")) {
      scope.append(" and r.status = :status");
      bindings.put("status", UserStatus.valueOf(params.get("status")));
    }
    if (params.containsKey("id")) {
      scope.append(" and r.id = :id");
      bindings.put("id", UUID.fromString(params.get("id")));
    }
    if (params.containsKey("ids")) {
      var ids = params.get("ids").split(",", -1);
      if (ids.length > 100) throw new IllegalArgumentException("Select at most 100 users.");
      scope.append(" and r.id in :ids");
      bindings.put("ids", Arrays.stream(ids).map(UUID::fromString).toList());
    }
    return reader.read(
        PlatformUser.class, scope.toString(), bindings, columns, "r.displayName", params, page);
  }

  public record UserChoice(
      UUID id, String code, String name, String username, String phoneNumber) {}
}
