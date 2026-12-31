package zw.ac.uz.emhare.coreidentity.audit;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.Set;
import java.util.UUID;

/**
 * Only allow-listed fields cross the audit boundary. No login form values or session tokens.
 *
 * @author Tinashe K
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KeycloakLoginError(
    String id,
    long time,
    String type,
    String clientId,
    String userId,
    String ipAddress,
    String error) {
  private static final Set<String> AUTHENTICATION_ERRORS =
      Set.of(
          "invalid_user_credentials",
          "user_not_found",
          "user_disabled",
          "user_temporarily_disabled",
          "invalid_user",
          "identity_provider_login_failure",
          "username_missing",
          "password_missing",
          "password_rejected",
          "generic_authentication_error",
          "credential_not_found");

  public UUID subject() {
    if (userId == null) return null;
    try {
      return UUID.fromString(userId);
    } catch (IllegalArgumentException unsupportedSubject) {
      return null;
    }
  }

  boolean isAttemptFor(String client) {
    return "LOGIN_ERROR".equals(type)
        && client.equals(clientId)
        && id != null
        && !id.isBlank()
        && time > 0
        && error != null
        && AUTHENTICATION_ERRORS.contains(error);
  }
}
