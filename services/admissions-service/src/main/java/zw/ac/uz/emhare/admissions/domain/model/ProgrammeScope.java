package zw.ac.uz.emhare.admissions.domain.model;

import static zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeProgrammeRule.Kind.*;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.*;
import zw.ac.uz.emhare.admissions.domain.model.ApplicationTypeProgrammeRule.Kind;

/** Match any selected group, then apply the individual overrides. @author Tinashe K */
public record ProgrammeScope(
    @NotNull @Size(max = 5000) Set<@NotNull UUID> programmeLevelIds,
    @NotNull @Size(max = 5000) Set<@NotNull UUID> programmeTypeIds,
    @NotNull @Size(max = 5000) Set<@NotNull UUID> academicUnitIds,
    @NotNull @Size(max = 5000) Set<@NotNull UUID> excludedProgrammeIds) {

  static ProgrammeScope from(List<ApplicationTypeProgrammeRule> rules) {
    var targets = new EnumMap<Kind, Set<UUID>>(Kind.class);
    for (var kind : Kind.values()) targets.put(kind, new LinkedHashSet<>());
    for (var rule : rules) {
      if (!rule.isDeleted()) targets.get(rule.kind()).add(rule.targetId());
    }
    return new ProgrammeScope(
        targets.get(PROGRAMME_LEVEL),
        targets.get(PROGRAMME_TYPE),
        targets.get(ACADEMIC_UNIT),
        targets.get(EXCLUDE_PROGRAMME));
  }

  Map<Kind, Set<UUID>> targets() {
    return Map.of(
        PROGRAMME_LEVEL,
        programmeLevelIds,
        PROGRAMME_TYPE,
        programmeTypeIds,
        ACADEMIC_UNIT,
        academicUnitIds,
        EXCLUDE_PROGRAMME,
        excludedProgrammeIds);
  }

  public boolean hasRules() {
    return targets().values().stream().anyMatch(ids -> !ids.isEmpty());
  }
}
