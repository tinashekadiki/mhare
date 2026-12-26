package zw.ac.uz.emhare.notifications.api.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.notifications.domain.model.NotificationTemplate;

/**
 * @author Tinashe K
 */
class NotificationActionAuditTest {

  @Test
  void retriesAndActivationDoNotSubstituteForCancellationOrRetirementEvidence() {
    assertEquals(
        new NotificationApiModels.ManualAction("Automatic: Notification delivery retried.", 4),
        new NotificationApiModels.DeliveryRetry(null, 4).asAction());
    assertEquals(
        "Automatic: Notification template activated.",
        new NotificationApiModels.TemplateTransition(NotificationTemplate.Status.ACTIVE, null, 0)
            .reason());
    try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
      var validator = factory.getValidator();
      assertFalse(
          validator
              .validate(
                  new NotificationApiModels.TemplateTransition(
                      NotificationTemplate.Status.RETIRED, null, 2))
              .isEmpty());
      assertFalse(validator.validate(new NotificationApiModels.ManualAction(" ", 2)).isEmpty());
    }
  }
}
