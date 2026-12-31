package zw.ac.uz.emhare.coreidentity.audit;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.coreidentity.CoreRegisterPage;
import zw.ac.uz.emhare.coreidentity.audit.domain.model.AuditEvent;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.LoginEvent;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.LoginOutcome;

/**
 * Activity registers expose only the displayed fields. Evidence and login metadata stay on the
 * per-record detail endpoint.
 *
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class CoreEventRegister {
  private static final Map<String, List<String>> AUDIT_COLUMNS =
      Map.of(
          "occurredAt", List.of("r.occurredAt"),
          "summary", List.of("r.summary"),
          "subjectType", List.of("r.subjectType"),
          "eventType", List.of("r.eventType"),
          "actorUserId", List.of("coalesce(cast(r.actorUserId as string), 'System')"));
  private static final Map<String, List<String>> LOGIN_COLUMNS =
      Map.of(
          "occurredAt", List.of("r.occurredAt"),
          "email", List.of("r.email"),
          "username", List.of("r.username"),
          "outcome", List.of("r.outcome"),
          "ipAddress", List.of("r.ipAddress"));
  private final RegisterReader reader;

  public CoreEventRegister(RegisterReader reader) {
    this.reader = reader;
  }

  public CoreRegisterPage<AuditRow> auditEvents(Map<String, String> params) {
    var page =
        reader.read(
            AuditEvent.class,
            "from AuditEvent r where r.deletedAt is null",
            Map.of(),
            AUDIT_COLUMNS,
            "r.occurredAt desc",
            params,
            CoreRegisterPage.request(params));
    return CoreRegisterPage.from(
        page,
        event ->
            new AuditRow(
                event.getId(),
                event.getOccurredAt(),
                event.getSummary(),
                event.getSubjectType(),
                event.getEventType(),
                event.getActorUserId()));
  }

  public CoreRegisterPage<LoginRow> loginEvents(Map<String, String> params) {
    var page =
        reader.read(
            LoginEvent.class,
            "from LoginEvent r where r.deletedAt is null",
            Map.of(),
            LOGIN_COLUMNS,
            "r.occurredAt desc",
            params,
            CoreRegisterPage.request(params));
    return CoreRegisterPage.from(
        page,
        event ->
            new LoginRow(
                event.getId(),
                event.getOccurredAt(),
                event.getEmail(),
                event.getUsername(),
                event.getOutcome(),
                event.getIpAddress()));
  }

  public CoreRegisterPage<UserLoginRow> userLoginEvents(UUID userId, Map<String, String> params) {
    var page =
        reader.read(
            LoginEvent.class,
            "from LoginEvent r where r.deletedAt is null and r.user.id = :userId",
            Map.of("userId", userId),
            Map.of(
                "occurredAt",
                List.of("r.occurredAt"),
                "outcome",
                List.of("r.outcome"),
                "ipAddress",
                List.of("r.ipAddress"),
                "userAgent",
                List.of("r.userAgent")),
            "r.occurredAt desc",
            params,
            CoreRegisterPage.request(params));
    return CoreRegisterPage.from(
        page,
        event ->
            new UserLoginRow(
                event.getId(),
                event.getOccurredAt(),
                event.getOutcome(),
                event.getIpAddress(),
                event.getUserAgent()));
  }

  public record UserLoginRow(
      UUID id, Instant occurredAt, LoginOutcome outcome, String ipAddress, String userAgent) {}

  public record AuditRow(
      UUID id,
      Instant occurredAt,
      String summary,
      String subjectType,
      String eventType,
      UUID actorUserId) {}

  public record LoginRow(
      UUID id,
      Instant occurredAt,
      String email,
      String username,
      LoginOutcome outcome,
      String ipAddress) {}
}
