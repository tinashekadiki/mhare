package zw.ac.uz.emhare.common.approval;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;
import zw.ac.uz.emhare.common.security.permission.EmharePermissionAuthorities;

/**
 * Each service supplies its own pending stages, decision permissions and prior actors. Filter
 * before counting or paging. The owning decision endpoint rechecks eligibility on submission.
 *
 * @author Tinashe K
 */
@RestController
@ConditionalOnProperty(name = "emhare.approval-path")
public class ApprovalTaskController {
  private final NamedParameterJdbcTemplate database;
  private final EmhareCurrentUserResolver users;
  private final String query;
  private final List<Scope> scopes;

  /** Supply local actor and unit restrictions where a decision also checks a Core profile. */
  public interface Scope {
    void bind(Authentication authentication, Map<String, Object> parameters);
  }

  public ApprovalTaskController(
      NamedParameterJdbcTemplate database,
      EmhareCurrentUserResolver users,
      List<Scope> scopes,
      @Value("classpath:approval-tasks.sql") Resource projection)
      throws IOException {
    this.database = database;
    this.scopes = scopes;
    this.users = users;
    this.query =
        """
with candidates(permission,id,title,reference,destination,requested_at,prior_actors) as (
%s
), eligible as (
  select id,title,reference,destination,requested_at from candidates
  where permission in (:permissions)
    and (:override or not (prior_actors && array[cast(:actor as uuid),cast(:subject as uuid)]))
), matching as (
  select * from eligible
  where strpos(lower(concat_ws(' ',title,reference)),lower(:search)) > 0
)
select counts.*, page.* from
  (select (select count(*) from eligible) as pending, count(*) as total from matching) counts
  left join (select * from matching order by requested_at, id limit :size offset :offset) page on true
order by requested_at,id
"""
            .formatted(projection.getContentAsString(StandardCharsets.UTF_8));
  }

  public record Item(
      UUID id, String title, String reference, String destination, Instant requestedAt) {}

  public record Page(List<Item> items, long totalElements, long pendingCount) {}

  @GetMapping("/api/${emhare.approval-path}/approval-tasks")
  @PreAuthorize("isAuthenticated()")
  @DeclaresPermissions(
      existingOnly = true,
      value = {})
  @Transactional(readOnly = true)
  public Page list(
      Authentication authentication,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "5") int size,
      @RequestParam(defaultValue = "") String search) {
    var user =
        users
            .fromAuthentication(authentication)
            .orElseThrow(() -> new AccessDeniedException("Sign in to view tasks."));
    if (user.auditUserId() == null) throw new AccessDeniedException("Missing staff identity.");
    if (page < 0 || size < 1 || size > 25 || search.length() > 200)
      throw new IllegalArgumentException("Invalid task page or search.");
    var permissions =
        authentication.getAuthorities().stream()
            .map(a -> a.getAuthority())
            .filter(code -> code.startsWith(EmharePermissionAuthorities.PREFIX))
            .map(code -> code.substring(EmharePermissionAuthorities.PREFIX.length()))
            .toList();
    if (permissions.isEmpty()) return new Page(List.of(), 0, 0);
    var params = new HashMap<String, Object>();
    params.put("actor", user.auditUserId());
    params.put("subject", user.keycloakUserId());
    params.put("override", user.hasRealmRole("system-admin"));
    params.put("permissions", permissions);
    params.put("search", search.strip());
    params.put("size", size);
    params.put("offset", (long) page * size);
    scopes.forEach(scope -> scope.bind(authentication, params));
    return database.query(
        query,
        params,
        rows -> {
          var items = new ArrayList<Item>();
          rows.next();
          long total = rows.getLong("total"), pending = rows.getLong("pending");
          do {
            UUID id = rows.getObject("id", UUID.class);
            if (id != null)
              items.add(
                  new Item(
                      id,
                      rows.getString("title"),
                      rows.getString("reference"),
                      rows.getString("destination"),
                      rows.getTimestamp("requested_at").toInstant()));
          } while (rows.next());
          return new Page(items, total, pending);
        });
  }
}
