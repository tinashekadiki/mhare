package zw.ac.uz.emhare.notifications;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import tools.jackson.databind.ObjectMapper;
import zw.ac.uz.emhare.notifications.domain.model.NotificationRequest;

/** HTTPS JSON gateway. Acceptance requires a gateway message ID. @author Tinashe K */
final class SmsGateway implements NotificationDeliveryProvider {
  private final HttpClient client;
  private final ObjectMapper mapper;
  private final URI endpoint;
  private final String sender;
  private final String token;

  SmsGateway(HttpClient client, ObjectMapper mapper, URI endpoint, String sender, String token) {
    this.client = client;
    this.mapper = mapper;
    this.endpoint = endpoint;
    this.sender = sender;
    this.token = token;
  }

  @Override
  public String code() {
    return "SMS_HTTPS";
  }

  @Override
  public DeliveryResult deliver(NotificationRequest request) {
    return send(request.getRecipientAddress(), request.getBody(), request.getId());
  }

  DeliveryResult send(String recipient, String body, UUID id) {
    if (!recipient.matches("\\+[1-9][0-9]{7,14}"))
      return DeliveryResult.failed(
          false,
          "SMS_NUMBER_INVALID",
          "Use an international phone number starting with +.",
          Map.of());
    var payload =
        mapper.writeValueAsString(Map.of("to", recipient, "from", sender, "message", body));
    var request =
        HttpRequest.newBuilder(endpoint)
            .timeout(Duration.ofSeconds(12))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + token)
            .header("Idempotency-Key", id.toString())
            .POST(HttpRequest.BodyPublishers.ofString(payload))
            .build();
    try {
      var response = client.send(request, HttpResponse.BodyHandlers.ofString());
      int status = response.statusCode();
      if (status >= 200 && status < 300) {
        var json = mapper.readTree(response.body());
        var reference = json.path("messageId").asString("");
        if (reference.matches("[a-zA-Z0-9_.:-]{1,120}") && json.path("accepted").asBoolean(true))
          return DeliveryResult.sent(reference, Map.of("status", status));
      }
      return DeliveryResult.failed(
          status == 429 || status >= 500,
          "SMS_REJECTED",
          "Gateway did not confirm acceptance. HTTP " + status,
          Map.of());
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      return failure();
    } catch (Exception unavailable) {
      return failure();
    }
  }

  private DeliveryResult failure() {
    return DeliveryResult.failed(
        true, "SMS_UNAVAILABLE", "No valid response from the SMS gateway.", Map.of());
  }
}
