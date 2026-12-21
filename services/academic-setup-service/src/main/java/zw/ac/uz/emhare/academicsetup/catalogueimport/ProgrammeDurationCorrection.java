package zw.ac.uz.emhare.academicsetup.catalogueimport;

import java.util.*;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.academicsetup.catalogueimport.CatalogueImportService.*;
import zw.ac.uz.emhare.academicsetup.domain.model.Programme;
import zw.ac.uz.emhare.academicsetup.infrastructure.persistence.CatalogueCodeLookup;

/**
 * Only an explicitly reviewed original file can identify durations entered as years. @author
 * Tinashe K
 */
@Service
public class ProgrammeDurationCorrection {
  private static final List<String> ORIGINAL_COLUMNS =
      CatalogueDataset.PROGRAMMES.template.columns().stream()
          .map(name -> name.replace("DurationYears", "DurationPeriods"))
          .toList();
  private final CatalogueCodeLookup lookup;

  public ProgrammeDurationCorrection(CatalogueCodeLookup lookup) {
    this.lookup = lookup;
  }

  @Transactional
  public Result review(String filename, byte[] bytes, Mode mode, String expectedDigest) {
    return review(filename, bytes, mode, expectedDigest, CatalogueProgress.unobserved());
  }

  @Transactional
  public Result review(
      String filename, byte[] bytes, Mode mode, String expectedDigest, CatalogueProgress progress) {
    var errors = new ArrayList<RowIssue>();
    var skipped = new ArrayList<RowIssue>();
    var rows = CatalogueFileReader.read(filename, bytes, ORIGINAL_COLUMNS, errors);
    progress.start(rows.size(), errors.size());
    var matches =
        lookup.programmesForCorrection(
            rows.stream().map(row -> row.text("code").toUpperCase(Locale.ROOT)).toList());
    var seen = new HashSet<String>();
    var changes = new ArrayList<Programme>();
    var preview = new ArrayList<Map<String, String>>();
    var approval = new StringBuilder("programme-years/").append(DigestUtils.sha256Hex(bytes));
    for (var row : rows) {
      String code = row.text("code").toUpperCase(Locale.ROOT);
      var programme = matches.get(code);
      try {
        if (!seen.add(code))
          throw new IllegalArgumentException("Duplicate programme code in file.");
        if (programme == null)
          throw new IllegalArgumentException("No current programme with this code.");
        if (!matchesOriginal(programme, row))
          throw new IllegalArgumentException(
              "Programme details differ from the original file. Review individually.");
        int minimum = row.integer("minimumDurationPeriods");
        int maximum = row.integer("maximumDurationPeriods");
        if (minimum < 1 || maximum < minimum || maximum > 50)
          throw new IllegalArgumentException(
              "Original year values must be whole numbers from 1 to 50, with maximum at least"
                  + " minimum.");
        approval.append('/').append(programme.getId()).append('/').append(programme.getVersion());
        if (programme.getMinimumDurationPeriods() == minimum * 2
            && programme.getMaximumDurationPeriods() == maximum * 2) {
          skipped.add(new RowIssue(row.number(), code, "Already correct.", false));
          continue;
        }
        if (programme.getMinimumDurationPeriods() != minimum
            || programme.getMaximumDurationPeriods() != maximum)
          throw new IllegalArgumentException(
              "Stored durations differ from the original file. Review individually.");
        changes.add(programme);
        preview.add(
            Map.of(
                "rowNumber",
                Integer.toString(row.number()),
                "code",
                code,
                "name",
                programme.getName(),
                "ownerCode",
                row.text("ownerCode"),
                "previousMinimumYears",
                Double.toString(minimum / 2.0),
                "previousMaximumYears",
                Double.toString(maximum / 2.0),
                "minimumDurationYears",
                Integer.toString(minimum),
                "maximumDurationYears",
                Integer.toString(maximum)));
      } catch (IllegalArgumentException invalid) {
        errors.add(new RowIssue(row.number(), code, invalid.getMessage(), false));
      } finally {
        progress.reviewed();
      }
    }
    errors.sort(Comparator.comparingInt(RowIssue::row));
    String digest = DigestUtils.sha256Hex(approval.toString());
    if (mode == Mode.APPLY) {
      if (!errors.isEmpty() || changes.isEmpty() || !digest.equals(expectedDigest))
        throw new IllegalArgumentException(
            "Preview the original file again before correcting durations.");
      for (var programme : changes) {
        programme.update(
            programme.getOwningAcademicUnit(),
            programme.getProgrammeType(),
            programme.getProgrammeLevel(),
            programme.getCode(),
            programme.getName(),
            programme.getAwardName(),
            programme.getMinimumDurationPeriods() * 2,
            programme.getMaximumDurationPeriods() * 2,
            programme.getLegacyProgrammeCode(),
            "Corrected original programme import durations from semesters to years.",
            programme.getVersion());
      }
    }
    return new Result(
        mode, errors.isEmpty() ? digest : "", changes.size(), preview, errors, skipped);
  }

  private boolean matchesOriginal(Programme programme, CatalogueRow row) {
    return programme.getName().equals(row.text("name"))
        && programme.getAwardName().equals(row.text("awardName"))
        && programme.getOwningAcademicUnit().getCode().equalsIgnoreCase(row.text("ownerCode"))
        && programme.getProgrammeType().getCode().equalsIgnoreCase(row.text("typeCode"))
        && programme.getProgrammeLevel().getCode().equalsIgnoreCase(row.text("levelCode"))
        && Objects.equals(programme.getLegacyProgrammeCode(), row.optional("legacyProgrammeCode"));
  }
}
