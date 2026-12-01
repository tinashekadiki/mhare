package zw.ac.uz.emhare.studentrecords.registration.governance;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.studentrecords.registration.domain.model.RegistrationType;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowContext;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowStatus;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindowType;
import zw.ac.uz.emhare.studentrecords.registration.governance.infrastructure.persistence.RegistrationWindowRepository;

/**
 * Selects one deterministic, most-specific open policy and fails closed on ambiguity. @author
 * Tinashe K
 */
@Service
public class RegistrationWindowPolicyService {
  private final RegistrationWindowRepository repository;
  private final Clock clock;

  public RegistrationWindowPolicyService(RegistrationWindowRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public Optional<ResolvedRegistrationWindow> resolve(
      RegistrationWindowContext context, RegistrationType requestedType) {
    Instant now = clock.instant();
    RegistrationWindowType primaryType =
        requestedType == RegistrationType.LATE
            ? RegistrationWindowType.LATE
            : RegistrationWindowType.NORMAL;
    Optional<RegistrationWindow> primary = select(context, primaryType, now);
    if (primary.isPresent() || requestedType != RegistrationType.NORMAL) {
      return primary.map(
          window ->
              new ResolvedRegistrationWindow(window, primaryType == RegistrationWindowType.LATE));
    }
    return select(context, RegistrationWindowType.LATE, now)
        .map(window -> new ResolvedRegistrationWindow(window, true));
  }

  @Transactional(readOnly = true)
  public Optional<ResolvedRegistrationWindow> resolveExact(
      RegistrationWindowContext context, RegistrationType registrationType) {
    RegistrationWindowType type =
        registrationType == RegistrationType.LATE
            ? RegistrationWindowType.LATE
            : RegistrationWindowType.NORMAL;
    return select(context, type, clock.instant())
        .map(window -> new ResolvedRegistrationWindow(window, type == RegistrationWindowType.LATE));
  }

  @Transactional(readOnly = true)
  public Optional<RegistrationWindow> resolveForWindowType(
      RegistrationWindowContext context, RegistrationWindowType windowType) {
    return select(context, windowType, clock.instant());
  }

  public void validateLimits(
      ResolvedRegistrationWindow resolution, int moduleCount, BigDecimal totalCredits) {
    resolution.window().validateLimits(moduleCount, totalCredits);
  }

  private Optional<RegistrationWindow> select(
      RegistrationWindowContext context, RegistrationWindowType type, Instant now) {
    List<RegistrationWindow> matching =
        repository
            .findAllByAcademicPeriodIdAndWindowTypeAndStatusAndDeletedAtIsNullOrderByOpensAtAsc(
                context.academicPeriodId(), type, RegistrationWindowStatus.ACTIVE)
            .stream()
            .filter(window -> window.isOpenAt(now) && window.appliesTo(context))
            .sorted(Comparator.comparingInt(RegistrationWindow::specificity).reversed())
            .toList();
    if (matching.size() > 1 && matching.get(0).specificity() == matching.get(1).specificity()) {
      throw new IllegalStateException(
          "Registration is blocked because equally specific active "
              + type.name().toLowerCase(java.util.Locale.ROOT)
              + " windows overlap. Registry must retire or narrow one policy.");
    }
    return matching.stream().findFirst();
  }

  public record ResolvedRegistrationWindow(RegistrationWindow window, boolean late) {}
}
