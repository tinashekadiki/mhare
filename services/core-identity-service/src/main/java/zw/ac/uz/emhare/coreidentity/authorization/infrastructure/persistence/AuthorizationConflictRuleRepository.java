package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.coreidentity.authorization.EffectiveAccessConflict;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationConflictRule;

/**
 * @author Tinashe K
 */
public interface AuthorizationConflictRuleRepository
    extends JpaRepository<AuthorizationConflictRule, UUID> {

  List<AuthorizationConflictRule> findByDeletedAtIsNullOrderBySeverityDesc();

  default List<EffectiveAccessConflict> findConflicts(Set<String> capabilityCodes) {
    if (capabilityCodes == null || capabilityCodes.isEmpty()) {
      return List.of();
    }
    return findByDeletedAtIsNullOrderBySeverityDesc().stream()
        .filter(rule -> rule.matches(capabilityCodes))
        .map(
            rule ->
                new EffectiveAccessConflict(
                    rule.getSeverity(),
                    rule.getCapabilityACode(),
                    rule.getCapabilityBCode(),
                    rule.getMessage()))
        .toList();
  }
}
