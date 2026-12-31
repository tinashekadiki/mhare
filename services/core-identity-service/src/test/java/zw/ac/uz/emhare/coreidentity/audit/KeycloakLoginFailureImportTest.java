package zw.ac.uz.emhare.coreidentity.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.junit.jupiter.api.Test;
import zw.ac.uz.emhare.coreidentity.integration.KeycloakIdentityProvisioningClient;

/**
 * @author Tinashe K
 */
class KeycloakLoginFailureImportTest {
  final KeycloakIdentityProvisioningClient source = mock(KeycloakIdentityProvisioningClient.class);
  final LoginFailureStore store = mock(LoginFailureStore.class);
  final KeycloakLoginFailureImport job =
      new KeycloakLoginFailureImport(source, store, "emhare-web");
  final Instant until = Instant.parse("2026-12-31T12:00:00Z");
  final long end = until.toEpochMilli();
  final long start = until.minus(1, ChronoUnit.DAYS).toEpochMilli();

  @Test
  void pagesByRawCountAndSkipsOtherClientsSuccessesAndNonLoginErrors() {
    var page =
        new ArrayList<KeycloakLoginError>(
            Collections.nCopies(
                96,
                new KeycloakLoginError(
                    "a", end, "LOGIN_ERROR", "another", null, null, "user_not_found")));
    page.add(new KeycloakLoginError("b", end, "LOGIN", "emhare-web", null, null, null));
    page.add(
        new KeycloakLoginError(
            "c", end, "LOGIN_ERROR", "emhare-web", null, null, "invalid_redirect_uri"));
    page.add(
        new KeycloakLoginError(
            "d",
            end,
            "LOGIN_ERROR",
            "emhare-web",
            "not-a-uuid",
            null,
            "user_temporarily_disabled"));
    page.add(
        new KeycloakLoginError("e", end, "LOGIN_ERROR", "emhare-web", null, null, "user_disabled"));
    when(source.loginErrors("emhare-web", start, end, 0, 100)).thenReturn(page);
    when(source.loginErrors("emhare-web", start, end, 100, 100)).thenReturn(List.of());
    job.importThrough(until);
    verify(store).save(page.subList(98, 100));
    verify(source).loginErrors("emhare-web", start, end, 100, 100);
    assertThat(page.get(98).subject()).isNull();
  }

  @Test
  void overlappingPollResumesAfterOutageWithoutTruncatingHistory() {
    when(store.latest()).thenReturn(Optional.of(Instant.ofEpochMilli(start)));
    job.importThrough(until);
    verify(source).loginErrors("emhare-web", start - 120000, end, 0, 100);
  }

  @Test
  void outagesDoNotCreateFailuresOrStopLaterPolls() {
    when(source.loginErrors(anyString(), anyLong(), anyLong(), anyInt(), anyInt()))
        .thenThrow(new IllegalStateException("sensitive"))
        .thenReturn(List.of());
    job.poll();
    job.poll();
    verify(store, never()).save(any());
    verify(store, times(2)).latest();
  }

  @Test
  void rejectsIncompleteEvents() {
    for (String id : Arrays.asList(null, "", "  ")) {
      assertThat(
              new KeycloakLoginError(
                      id, end, "LOGIN_ERROR", "emhare-web", null, null, "user_not_found")
                  .isAttemptFor("emhare-web"))
          .isFalse();
    }
    assertThat(
            new KeycloakLoginError(
                    "key", 0, "LOGIN_ERROR", "emhare-web", null, null, "user_not_found")
                .isAttemptFor("emhare-web"))
        .isFalse();
    assertThat(
            new KeycloakLoginError("key", end, "LOGIN_ERROR", "emhare-web", null, null, null)
                .isAttemptFor("emhare-web"))
        .isFalse();
    assertThat(
            new KeycloakLoginError(
                    "key", end, "LOGIN_ERROR", "emhare-web", null, null, "invalid_user_credentials")
                .isAttemptFor("emhare-web"))
        .isTrue();
  }
}
