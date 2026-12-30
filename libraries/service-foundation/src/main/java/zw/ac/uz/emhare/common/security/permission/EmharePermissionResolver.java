package zw.ac.uz.emhare.common.security.permission;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Resolves the caller's current grants through Core Identity. A projected token role can be missing
 * or expired, so the role catalogue alone cannot establish a caller's permissions.
 *
 * @author Tinashe K
 */
@Component
public class EmharePermissionResolver {

  private static final Logger log = LoggerFactory.getLogger(EmharePermissionResolver.class);
  private static final int MAX_USER_ENTRIES = 10_000;

  private final EffectivePermissionSource source;
  private final Duration ttl;
  private final Clock clock;
  private final Map<Caller, Cached<Set<String>>> userPermissions = new ConcurrentHashMap<>();

  @Autowired
  public EmharePermissionResolver(EffectivePermissionSource source, Environment environment) {
    this(
        source,
        environment.getProperty(
            "emhare.permissions.cache-ttl", Duration.class, Duration.ofSeconds(30)),
        Clock.systemUTC());
  }

  EmharePermissionResolver(EffectivePermissionSource source, Duration ttl, Clock clock) {
    this.source = source;
    this.ttl = ttl;
    this.clock = clock;
  }

  private record Caller(String issuer, String subject, Instant issuedAt, String tokenId) {}

  /** Drops cached answers after an authorization change. */
  public void invalidate() {
    userPermissions.clear();
  }

  public Set<String> permissions(Jwt jwt) {
    if (jwt.getSubject() == null || jwt.getSubject().isBlank()) return Set.of();
    var key =
        new Caller(jwt.getClaimAsString("iss"), jwt.getSubject(), jwt.getIssuedAt(), jwt.getId());
    Cached<Set<String>> cached = userPermissions.get(key);
    if (cached != null && cached.freshAt(clock.instant(), ttl)) {
      return cached.value();
    }
    try {
      Set<String> loaded = Set.copyOf(source.userPermissions(jwt));
      if (userPermissions.size() >= MAX_USER_ENTRIES) {
        Instant now = clock.instant();
        userPermissions.values().removeIf(entry -> !entry.freshAt(now, ttl));
      }
      userPermissions.put(key, new Cached<>(loaded, clock.instant()));
      return loaded;
    } catch (RuntimeException exception) {
      log.warn(
          "Effective permissions could not be loaded from Core Identity. ({})",
          exception.getClass().getSimpleName());
      return Set.of();
    }
  }

  private record Cached<T>(T value, Instant loadedAt) {
    boolean freshAt(Instant now, Duration maximumAge) {
      return loadedAt.plus(maximumAge).isAfter(now);
    }
  }
}
