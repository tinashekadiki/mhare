package zw.ac.uz.emhare.admissions.domain.model;

import java.util.List;

/**
 * @author Tinashe K
 */
public enum EntryType {
  NORMAL,
  SPECIAL,
  MATURE;

  public void requireAllowed(QualificationLevel level) {
    if (level == QualificationLevel.O_LEVEL || this == MATURE) return;
    if ((this == NORMAL) != (level == QualificationLevel.A_LEVEL))
      throw new IllegalArgumentException("Choose a qualification for your entry type.");
  }

  public String missing(List<QualificationLevel> completed) {
    if (!completed.contains(QualificationLevel.O_LEVEL)) return "Complete O Level.";
    if (this == NORMAL && !completed.contains(QualificationLevel.A_LEVEL))
      return "Complete A Level.";
    if (this == SPECIAL
        && completed.stream()
            .noneMatch(
                level ->
                    level != QualificationLevel.O_LEVEL && level != QualificationLevel.A_LEVEL))
      return "Complete your other qualification.";
    return null;
  }
}
