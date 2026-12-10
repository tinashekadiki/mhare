package zw.ac.uz.emhare.admissions.domain.model;

import java.util.List;
import java.util.UUID;

/** One preference in a ranked application, with its selected entry options. @author Tinashe K */
public record ProgrammeChoiceSelection(UUID programmeId, List<UUID> entryOptionIds) {
  public ProgrammeChoiceSelection {
    entryOptionIds = entryOptionIds == null ? List.of() : List.copyOf(entryOptionIds);
  }
}
