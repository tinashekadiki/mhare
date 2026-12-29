package zw.ac.uz.emhare.common.security.permission;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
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
 * Expands a caller's token into permission codes, caching Core's answers so most requests need no
 * network call. Tokens carry only eMhare role codes (to stay small); permissions are looked up
 * here. When Core cannot answer and nothing usable is cached, the caller gets no permissions (fail
 * closed).
 *
 * @author Tinashe K
 */
@Component
public class EmharePermissionResolver {

  private static final Logger log = LoggerFactory.getLogger(EmharePermissionResolver.class);
  private static final Duration STALE_LIMIT = Duration.ofMinutes(10);
  private static final int MAX_USER_ENTRIES = 10_000;

  private final EffectivePermissionSource source;
  private final Duration ttl;
  private final Clock clock;
  private final Map<String, Cached<Set<String>>> userPermissions = new ConcurrentHashMap<>();
  private volatile Cached<Map<String, Set<String>>> rolePermissionMap;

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

  /** Permission codes the token's caller holds. */
  public Set<String> permissions(Jwt jwt) {
    Set<String> roleCodes = EmharePermissionAuthorities.roleCodes(jwt);
    if (roleCodes.isEmpty()) {
      return userPermissions(jwt);
    }
    Map<String, Set<String>> map = rolePermissionMap(jwt);
    Set<String> permissions = new LinkedHashSet<>();
    for (String roleCode : roleCodes) {
      permissions.addAll(map.getOrDefault(roleCode, Set.of()));
    }
    return permissions;
  }

  /** Drops cached answers, for example after a role is published or an assignment changes. */
  public void invalidate() {
    rolePermissionMap = null;
    userPermissions.clear();
  }

  private Map<String, Set<String>> rolePermissionMap(Jwt jwt) {
    Cached<Map<String, Set<String>>> cached = rolePermissionMap;
    if (cached != null && cached.freshAt(clock.instant(), ttl)) {
      return cached.value();
    }
    try {
      Map<String, Set<String>> loaded = Map.copyOf(source.rolePermissionMap(jwt));
      rolePermissionMap = new Cached<>(loaded, clock.instant());
      return loaded;
    } catch (RuntimeException exception) {
      log.warn(
          "Role permission map could not be refreshed from Core Identity. ({})",
          exception.getClass().getSimpleName());
      return cached != null && cached.freshAt(clock.instant(), STALE_LIMIT)
          ? cached.value()
          : Map.of();
    }
  }

  private Set<String> userPermissions(Jwt jwt) {
    String key = jwt.getSubject() + "|" + jwt.getIssuedAt();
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
      return cached != null && cached.freshAt(clock.instant(), STALE_LIMIT)
          ? cached.value()
          : Set.of();
    }
  }

  private record Cached<T>(T value, Instant loadedAt) {
    boolean freshAt(Instant now, Duration maximumAge) {
      return loadedAt.plus(maximumAge).isAfter(now);
    }
  }
}
