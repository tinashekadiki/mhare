package zw.ac.uz.emhare.admissions.application;

import jakarta.transaction.Transactional;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import zw.ac.uz.emhare.admissions.api.model.ConfigureAdmissionQuotasRequest;
import zw.ac.uz.emhare.admissions.domain.model.AdmissionQuota;
import zw.ac.uz.emhare.admissions.infrastructure.persistence.AdmissionQuotaRepository;
import zw.ac.uz.emhare.common.persistence.AuditDescription;
import zw.ac.uz.emhare.common.persistence.EmhareRevisionContext;

/**
 * Maintains intake Programme quotas without using them as admission decision gates. @author Tinashe
 * K
 */
@Service
public class AdmissionQuotaConfigurationService {
  private final AdmissionQuotaRepository repository;

  public AdmissionQuotaConfigurationService(AdmissionQuotaRepository repository) {
    this.repository = repository;
  }

  @Transactional
  public List<AdmissionQuotaSummary> configure(
      UUID intakeId, UUID actorUserId, ConfigureAdmissionQuotasRequest request) {
    return applyChanges(intakeId, actorUserId, request, true);
  }

  @Transactional
  public List<AdmissionQuotaSummary> updateGeneral(
      UUID intakeId, UUID actorUserId, ConfigureAdmissionQuotasRequest request) {
    return applyChanges(intakeId, actorUserId, request, false);
  }

  private List<AdmissionQuotaSummary> applyChanges(
      UUID intakeId,
      UUID actorUserId,
      ConfigureAdmissionQuotasRequest request,
      boolean replaceAll) {
    requireDistinctScopes(request.quotas());
    String correlationId = EmhareRevisionContext.getCorrelationId().orElse(null);
    EmhareRevisionContext.setRequestMetadata(
        correlationId,
        AuditDescription.routine(request.changeReason(), "Programme capacities configured."));
    try {
      Map<QuotaScope, AdmissionQuota> existingByScope = new LinkedHashMap<>();
      List<AdmissionQuota> existing =
          replaceAll
              ? repository
                  .findAllByIntakeIdAndDeletedAtIsNullOrderByProgrammeCodeAscQuotaTypeCodeAsc(
                      intakeId)
              : repository.lockGeneralQuotas(
                  intakeId,
                  request.quotas().stream()
                      .map(ConfigureAdmissionQuotasRequest.QuotaInput::programmeId)
                      .toList());
      existing.forEach(
          quota ->
              existingByScope.put(scope(quota.getProgrammeId(), quota.getQuotaTypeCode()), quota));
      Set<QuotaScope> requestedScopes = new HashSet<>();
      for (ConfigureAdmissionQuotasRequest.QuotaInput input : request.quotas()) {
        QuotaScope requestedScope = scope(input.programmeId(), input.quotaTypeCode());
        if (!replaceAll && !"GENERAL".equals(requestedScope.quotaTypeCode())) {
          throw new IllegalArgumentException("Intake setup can update only GENERAL capacity.");
        }
        requestedScopes.add(requestedScope);
        AdmissionQuota quota = existingByScope.get(requestedScope);
        if (!replaceAll && input.expectedVersion() != (quota == null ? 0 : quota.getVersion())) {
          throw new IllegalStateException("Programme quota changed. Refresh before retrying.");
        }
        if (!replaceAll && input.capacity() == 0) {
          if (input.reservedCapacity() != 0)
            throw new IllegalArgumentException(
                "Reserved places require a positive total capacity.");
          if (quota != null) quota.markDeleted(actorUserId);
          continue;
        }
        if (quota == null) {
          quota =
              new AdmissionQuota(
                  intakeId,
                  input.programmeId(),
                  input.programmeCode(),
                  input.programmeName(),
                  input.quotaTypeCode(),
                  input.capacity(),
                  input.reservedCapacity());
          existingByScope.put(requestedScope, quota);
        } else {
          quota.configure(
              input.programmeCode(),
              input.programmeName(),
              input.quotaTypeCode(),
              input.capacity(),
              input.reservedCapacity(),
              input.expectedVersion());
        }
      }
      existingByScope.entrySet().stream()
          .filter(entry -> replaceAll && !requestedScopes.contains(entry.getKey()))
          .forEach(entry -> entry.getValue().markDeleted(actorUserId));
      repository.saveAllAndFlush(List.copyOf(existingByScope.values()));
      return replaceAll
          ? current(intakeId)
          : existingByScope.values().stream()
              .filter(quota -> !quota.isDeleted())
              .map(this::summary)
              .toList();
    } finally {
      EmhareRevisionContext.setRequestMetadata(correlationId, null);
    }
  }

  @Transactional
  public List<AdmissionQuotaSummary> current(UUID intakeId) {
    return repository
        .findAllByIntakeIdAndDeletedAtIsNullOrderByProgrammeCodeAscQuotaTypeCodeAsc(intakeId)
        .stream()
        .map(this::summary)
        .toList();
  }

  @Transactional
  public List<AdmissionQuotaSummary> current(UUID intakeId, List<UUID> programmeIds) {
    if (programmeIds.isEmpty() || programmeIds.size() > 100)
      throw new IllegalArgumentException("Select between 1 and 100 programmes.");
    return repository.generalQuotas(intakeId, programmeIds).stream().map(this::summary).toList();
  }

  private void requireDistinctScopes(List<ConfigureAdmissionQuotasRequest.QuotaInput> inputs) {
    Set<QuotaScope> scopes = new HashSet<>();
    if (inputs.stream()
        .map(input -> scope(input.programmeId(), input.quotaTypeCode()))
        .anyMatch(scope -> !scopes.add(scope))) {
      throw new IllegalArgumentException(
          "Programme quota scopes must be distinct within an intake.");
    }
  }

  private QuotaScope scope(UUID programmeId, String quotaTypeCode) {
    return new QuotaScope(programmeId, quotaTypeCode.trim().toUpperCase(Locale.ROOT));
  }

  private AdmissionQuotaSummary summary(AdmissionQuota quota) {
    return new AdmissionQuotaSummary(
        quota.getId(),
        quota.getIntakeId(),
        quota.getProgrammeId(),
        quota.getProgrammeCode(),
        quota.getProgrammeName(),
        quota.getQuotaTypeCode(),
        quota.getCapacity(),
        quota.getReservedCapacity(),
        quota.getVersion());
  }

  private record QuotaScope(UUID programmeId, String quotaTypeCode) {}
}
