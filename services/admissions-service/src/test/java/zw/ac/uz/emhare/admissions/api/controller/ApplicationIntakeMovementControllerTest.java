package zw.ac.uz.emhare.admissions.api.controller;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.web.client.ResourceAccessException;
import zw.ac.uz.emhare.admissions.application.ApplicationIntakeMovementService;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;

/** A bulk intake move must preserve each case outcome and retry identity. @author Tinashe K */
class ApplicationIntakeMovementControllerTest {
  @Test
  void eachRequestedCaseReceivesItsOwnOrderedOutcome() {
    var movements = mock(ApplicationIntakeMovementService.class);
    var core = mock(CoreIdentityClient.class);
    var auth = mock(Authentication.class);
    var staff = mock(CoreIdentityClient.CoreCurrentUserProfile.class);
    when(core.syncCurrentUser(auth)).thenReturn(staff);
    UUID destination = UUID.randomUUID();
    String reason = "Move to the later intake", authorization = "Bearer fixture";
    var cases =
        java.util.stream.IntStream.range(0, 3)
            .mapToObj(
                index ->
                    new ApplicationIntakeMovementController.CaseRequest(
                        UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()))
            .toList();
    var completed =
        new ApplicationIntakeMovementService.Result(
            cases.get(2).applicationId(),
            UUID.randomUUID(),
            destination,
            "FEE_FREE",
            Instant.now());
    for (int index = 0; index < cases.size(); index++) {
      var item = cases.get(index);
      var call =
          when(
              movements.move(
                  item.applicationId(),
                  item.requestId(),
                  item.origin(),
                  destination,
                  reason,
                  staff,
                  authorization));
      switch (index) {
        case 0 -> call.thenThrow(new IllegalStateException("Already converted"));
        case 1 -> call.thenThrow(new ResourceAccessException("Registry offline"));
        default -> call.thenReturn(completed);
      }
    }
    var results =
        new ApplicationIntakeMovementController(movements, core)
            .move(
                auth,
                authorization,
                new ApplicationIntakeMovementController.Move(destination, reason, cases));
    assertThat(results)
        .extracting(ApplicationIntakeMovementController.Outcome::applicationId)
        .containsExactlyElementsOf(
            cases.stream()
                .map(ApplicationIntakeMovementController.CaseRequest::applicationId)
                .toList());
    assertThat(results.get(0).problem()).isEqualTo("Already converted");
    assertThat(results.get(1).problem()).contains("Retry with the same request");
    assertThat(results.get(0).movement()).isNull();
    assertThat(results.get(1).movement()).isNull();
    assertThat(results.get(2).movement()).isEqualTo(completed);
    assertThat(results.get(2).problem()).isNull();
  }
}
