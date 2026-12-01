package zw.ac.uz.emhare.studentrecords.registration.governance;

import java.time.Clock;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationGovernanceRequests.CreateWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.api.model.RegistrationWindowSummary;
import zw.ac.uz.emhare.studentrecords.registration.governance.domain.model.RegistrationWindow;
import zw.ac.uz.emhare.studentrecords.registration.governance.infrastructure.persistence.RegistrationWindowRepository;

/**
 * Governs creation, independent activation, and retirement of registration windows. @author Tinashe
 * K
 */
@Service
public class RegistrationWindowAdministrationService {
  private final RegistrationWindowRepository repository;
  private final Clock clock;

  public RegistrationWindowAdministrationService(
      RegistrationWindowRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  @Transactional
  public RegistrationWindowSummary create(CreateWindow command, UUID actorUserId) {
    if (repository.existsByCodeIgnoreCaseAndDeletedAtIsNull(command.code())) {
      throw new IllegalStateException("A registration window with this code already exists.");
    }
    RegistrationWindow window =
        repository.saveAndFlush(
            new RegistrationWindow(
                command.code(),
                command.name(),
                command.academicPeriodId(),
                command.windowType(),
                command.opensAt(),
                command.closesAt(),
                command.programmeLevelId(),
                command.academicUnitId(),
                command.programmeId(),
                command.studentType(),
                command.studyStage(),
                command.minimumModuleCount(),
                command.maximumModuleCount(),
                command.minimumCredits(),
                command.maximumCredits(),
                command.ruleConfigurationJson(),
                actorUserId,
                clock.instant()));
    return summary(window);
  }

  @Transactional
  public RegistrationWindowSummary activate(
      UUID windowId, long expectedVersion, String reason, UUID actorUserId) {
    RegistrationWindow window = requireWindow(windowId);
    requireVersion(window, expectedVersion);
    window.activate(actorUserId, reason, clock.instant());
    return summary(repository.saveAndFlush(window));
  }

  @Transactional
  public RegistrationWindowSummary retire(
      UUID windowId, long expectedVersion, String reason, UUID actorUserId) {
    RegistrationWindow window = requireWindow(windowId);
    requireVersion(window, expectedVersion);
    window.retire(actorUserId, reason, clock.instant());
    return summary(repository.saveAndFlush(window));
  }

  @Transactional(readOnly = true)
  public Page<RegistrationWindowSummary> list(Pageable pageable) {
    return repository.findAllByDeletedAtIsNullOrderByOpensAtDesc(pageable).map(this::summary);
  }

  private RegistrationWindow requireWindow(UUID id) {
    return repository
        .findByIdAndDeletedAtIsNull(id)
        .orElseThrow(() -> new IllegalArgumentException("Registration window was not found."));
  }

  private void requireVersion(RegistrationWindow window, long expectedVersion) {
    if (window.getVersion() != expectedVersion) {
      throw new IllegalStateException(
          "Registration window was changed by another user. Refresh before retrying.");
    }
  }

  private RegistrationWindowSummary summary(RegistrationWindow window) {
    return new RegistrationWindowSummary(
        window.getId(),
        window.getCode(),
        window.getName(),
        window.getAcademicPeriodId(),
        window.getWindowType(),
        window.getOpensAt(),
        window.getClosesAt(),
        window.getStatus(),
        window.getProgrammeLevelId(),
        window.getAcademicUnitId(),
        window.getProgrammeId(),
        window.getStudentType(),
        window.getStudyStage(),
        window.getMinimumModuleCount(),
        window.getMaximumModuleCount(),
        window.getMinimumCredits(),
        window.getMaximumCredits(),
        window.getRuleConfigurationJson(),
        window.getRequestedByUserId(),
        window.getRequestedAt(),
        window.getApprovedByUserId(),
        window.getApprovedAt(),
        window.getApprovalReason(),
        window.getRetiredByUserId(),
        window.getRetiredAt(),
        window.getRetirementReason(),
        window.getVersion());
  }
}
