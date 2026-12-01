package zw.ac.uz.emhare.finance.integration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import zw.ac.uz.emhare.common.web.ServiceDependencyUnavailableException;
import zw.ac.uz.emhare.finance.integration.CoreIdentityClient.AuthorizationAccessSummary;
import zw.ac.uz.emhare.finance.integration.CoreIdentityClient.AuthorizationGrant;
import zw.ac.uz.emhare.finance.integration.CoreIdentityClient.CoreCurrentUserProfile;
import zw.ac.uz.emhare.finance.integration.CoreIdentityClient.CoreUserSummary;
import zw.ac.uz.emhare.finance.integration.http.CoreIdentityHttpService;

/** Finance dynamic authorization boundary and failure classification. @author Tinashe K */
class CoreIdentityClientTest {

  @Test
  void usesBearerJwtAndSupportsLegacyAndDynamicCapabilitySources() {
    CoreIdentityHttpService http = mock(CoreIdentityHttpService.class);
    CoreIdentityClient client = new CoreIdentityClient(http);
    AuthorizationGrant grant =
        new AuthorizationGrant(
            UUID.randomUUID(),
            "FINANCE_REVIEWER",
            "FINANCE_CLEARANCE_APPROVE",
            "INSTITUTION",
            null);
    CoreCurrentUserProfile profile =
        new CoreCurrentUserProfile(
            new CoreUserSummary(UUID.randomUUID()),
            List.of(),
            List.of(),
            List.of("FINANCE_CLEARANCE_READ"),
            true,
            new AuthorizationAccessSummary(UUID.randomUUID(), List.of(grant), List.of(), 5));
    when(http.syncCurrentUser("Bearer finance-token")).thenReturn(profile);

    assertSame(profile, client.syncCurrentUser(token("finance-token")));
    assertTrue(profile.hasCapability("FINANCE_CLEARANCE_READ"));
    assertTrue(profile.hasCapability("FINANCE_CLEARANCE_APPROVE"));
    assertFalse(profile.hasCapability("FINANCE_CLEARANCE_MANAGE"));
    assertFalse(new CoreCurrentUserProfile(null, null, null, null, false, null).hasCapability("X"));
    assertFalse(
        new CoreCurrentUserProfile(
                null,
                null,
                null,
                List.of(),
                false,
                new AuthorizationAccessSummary(UUID.randomUUID(), null, List.of(), 0))
            .hasCapability("X"));
    verify(http).syncCurrentUser("Bearer finance-token");
  }

  @Test
  void classifiesEmptyRejectedUnavailableAndInvalidAuthentication() {
    CoreIdentityHttpService http = mock(CoreIdentityHttpService.class);
    CoreIdentityClient client = new CoreIdentityClient(http);
    JwtAuthenticationToken authentication = token("token");
    doReturn(null).when(http).syncCurrentUser(any());
    assertThrows(
        ServiceDependencyUnavailableException.class, () -> client.syncCurrentUser(authentication));

    doThrow(new HttpClientErrorException(HttpStatus.FORBIDDEN)).when(http).syncCurrentUser(any());
    assertThrows(AccessDeniedException.class, () -> client.syncCurrentUser(authentication));

    doThrow(new HttpServerErrorException(HttpStatus.BAD_GATEWAY)).when(http).syncCurrentUser(any());
    assertThrows(
        ServiceDependencyUnavailableException.class, () -> client.syncCurrentUser(authentication));

    ServiceDependencyUnavailableException unavailable =
        new ServiceDependencyUnavailableException("offline", null);
    doThrow(unavailable).when(http).syncCurrentUser(any());
    assertSame(
        unavailable,
        assertThrows(
            ServiceDependencyUnavailableException.class,
            () -> client.syncCurrentUser(authentication)));

    doThrow(new IllegalArgumentException("transport")).when(http).syncCurrentUser(any());
    assertThrows(
        ServiceDependencyUnavailableException.class, () -> client.syncCurrentUser(authentication));
    assertThrows(
        ServiceDependencyUnavailableException.class,
        () -> client.syncCurrentUser(new TestingAuthenticationToken("user", "password")));
  }

  private JwtAuthenticationToken token(String value) {
    Jwt jwt =
        Jwt.withTokenValue(value)
            .header("alg", "none")
            .subject(UUID.randomUUID().toString())
            .issuedAt(Instant.parse("2026-09-02T08:00:00Z"))
            .expiresAt(Instant.parse("2026-09-02T09:00:00Z"))
            .build();
    return new JwtAuthenticationToken(jwt);
  }
}
