package zw.ac.uz.emhare.notifications;

import jakarta.persistence.EntityManager;
import java.util.*;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.common.persistence.RegisterQuery;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.notifications.domain.model.*;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class NotificationRegister {
  private final EntityManager manager;
  private final RegisterReader reader;
  private final NotificationService service;

  public NotificationRegister(
      EntityManager manager, RegisterReader reader, NotificationService service) {
    this.manager = manager;
    this.reader = reader;
    this.service = service;
  }

  public record Result(List<?> items, long totalElements) {}

  public record TemplateChoice(
      String id,
      String code,
      String name,
      NotificationTemplate.Channel channel,
      String eventType,
      String locale) {}

  public Result read(String dataset, Map<String, String> params, int page, int size) {
    return switch (dataset) {
      case "templates" ->
          read(
              NotificationTemplate.class,
              params,
              page,
              size,
              "r.code, r.templateVersion desc",
              service::summary,
              "code",
              "templateVersion",
              "name",
              "eventType",
              "channel",
              "category",
              "status");
      case "requests" ->
          read(
              NotificationRequest.class,
              params,
              page,
              size,
              "r.scheduledAt desc",
              service::summary,
              "requestNumber",
              "eventType",
              "recipientAddress",
              "channel",
              "priority",
              "status",
              "providerDeliveryStatus",
              "attemptCount",
              "scheduledAt");
      case "consents" ->
          read(
              NotificationConsent.class,
              params,
              page,
              size,
              "r.recipientKey, r.category",
              service::summary,
              "recipientKey",
              "channel",
              "category",
              "status",
              "source",
              "effectiveFrom");
      case "eventInbox" ->
          read(
              NotificationEventInbox.class,
              params,
              page,
              size,
              "r.receivedAt desc",
              service::summary,
              "sourceService",
              "eventType",
              "status",
              "attemptCount",
              "receivedAt",
              "nextAttemptAt",
              "processingError");
      case "deliveryAttempts" ->
          read(
              NotificationDeliveryAttempt.class,
              params,
              page,
              size,
              "r.startedAt desc",
              service::summary,
              "notificationRequestId",
              "attemptNumber",
              "providerCode",
              "outcome",
              "providerMessageId",
              "completedAt",
              "errorMessage");
      case "providerCallbacks" ->
          read(
              NotificationProviderCallback.class,
              params,
              page,
              size,
              "r.receivedAt desc",
              service::summary,
              "providerCode",
              "providerEventId",
              "providerMessageId",
              "deliveryStatus",
              "occurredAt",
              "receivedAt",
              "errorMessage");
      case "inAppNotifications" ->
          read(
              InAppNotification.class,
              params,
              page,
              size,
              "r.deliveredAt desc",
              service::summary,
              "title",
              "recipientKey",
              "deliveredAt",
              "readAt",
              "notificationRequestId");

      default -> throw new IllegalArgumentException("Unknown notification register.");
    };
  }

  private <T> Result read(
      Class<T> type,
      Map<String, String> params,
      int page,
      int size,
      String order,
      Function<T, ?> project,
      String... fields) {
    var columns = new HashMap<String, List<String>>();
    for (var field : fields) columns.put(field, List.of("r." + field));
    String scope = "from " + type.getSimpleName() + " r where r.deletedAt is null";
    var bindings = new HashMap<String, Object>();
    if (params.containsKey("id")) {
      scope += " and r.id=:id";
      bindings.put("id", UUID.fromString(params.get("id")));
    }
    var result =
        reader.read(type, scope, bindings, columns, order, params, RegisterQuery.page(page, size));
    return new Result(result.map(project).getContent(), result.getTotalElements());
  }

  public Result templates(Map<String, String> params, int page, int size) {
    String scope = "from NotificationTemplate r where r.deletedAt is null and r.status=:status";
    var bindings = new HashMap<String, Object>();
    bindings.put("status", NotificationTemplate.Status.ACTIVE);
    if (params.containsKey("ids")) {
      scope += " and concat(r.code,':',cast(r.channel as string))=:selected";
      bindings.put("selected", params.get("ids"));
    }
    var result =
        reader.read(
            NotificationTemplate.class,
            scope,
            bindings,
            Map.of(
                "code",
                List.of("r.code"),
                "name",
                List.of("r.name"),
                "channel",
                List.of("r.channel")),
            "r.code, r.templateVersion desc",
            params,
            RegisterQuery.page(page, size));
    return new Result(
        result
            .map(
                t ->
                    new TemplateChoice(
                        t.getCode() + ":" + t.getChannel(),
                        t.getCode(),
                        "v" + t.getTemplateVersion() + " · " + t.getChannel(),
                        t.getChannel(),
                        t.getEventType(),
                        t.getLocale()))
            .getContent(),
        result.getTotalElements());
  }

  public Map<String, Long> summary() {
    var counts = new LinkedHashMap<String, Long>();
    counts.put("templates", count("NotificationTemplate"));
    counts.put("requests", count("NotificationRequest"));
    counts.put("consents", count("NotificationConsent"));
    counts.put("eventInbox", count("NotificationEventInbox"));
    counts.put("deliveryAttempts", count("NotificationDeliveryAttempt"));
    counts.put("providerCallbacks", count("NotificationProviderCallback"));
    counts.put("inAppNotifications", count("InAppNotification"));

    counts.put("dead", count("NotificationEventInbox where status='DEAD'"));
    counts.put("active", count("NotificationTemplate where status='ACTIVE'"));
    counts.put("unread", count("InAppNotification where readAt is null"));
    counts.put("delivered", count("NotificationProviderCallback where deliveryStatus='DELIVERED'"));
    counts.put("bounced", count("NotificationProviderCallback where deliveryStatus='BOUNCED'"));
    for (var row :
        manager
            .createQuery(
                "select r.status,count(r) from NotificationRequest r group by r.status order by"
                    + " r.status",
                Object[].class)
            .getResultList()) counts.put(row[0].toString(), (Long) row[1]);
    return counts;
  }

  private long count(String scope) {
    return manager.createQuery("select count(*) from " + scope, Long.class).getSingleResult();
  }

  public long unread(UUID recipient) {
    return manager
        .createQuery(
            "select count(r) from InAppNotification r where r.recipientUserId=:recipient and"
                + " r.readAt is null and r.deletedAt is null",
            Long.class)
        .setParameter("recipient", recipient)
        .getSingleResult();
  }

  public CampusRegister.Page inbox(UUID recipient, Map<String, String> params) {
    var scoped = new HashMap<>(params);
    scoped.put("recipientId", recipient.toString());
    scoped.remove("state");
    if (params.containsKey("filter.state")) scoped.put("state", scoped.remove("filter.state"));
    return new CampusRegister<InAppNotification>(
            manager, scoped, InAppNotification.class, service::summary, "r.deliveredAt desc")
        .scope("recipientId", "r.recipientUserId=:recipientId", UUID::fromString)
        .scope(
            "state",
            "(case when r.readAt is null then 'UNREAD' else 'READ' end)=:state",
            String::trim)
        .columns("title", "body", "deliveredAt", "readAt")
        .page(false);
  }
}
