package zw.ac.uz.emhare.academicsetup.catalogueimport;

import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Each file is one transaction. Preview never commits. Apply repeats validation before
 * saving. @author Tinashe K
 */
@Service
public class CatalogueImportService {
  public enum Mode {
    PREVIEW,
    APPLY
  }

  public record RowIssue(int row, String code, String message, boolean existingCode) {}

  public record Result(
      Mode mode,
      String digest,
      int rowCount,
      List<Map<String, String>> sample,
      List<RowIssue> errors,
      List<RowIssue> skipped) {}

  private final TransactionTemplate transactions;
  private final CatalogueRowWriter writer;

  public CatalogueImportService(PlatformTransactionManager manager, CatalogueRowWriter writer) {
    this.transactions = new TransactionTemplate(manager);
    this.writer = writer;
  }

  public Result process(
      CatalogueDataset dataset, String filename, byte[] file, Mode mode, String expectedDigest) {
    return process(dataset, filename, file, mode, expectedDigest, null);
  }

  /**
   * scopeId identifies the parent unit, owning unit, programme, or draft version, as appropriate to
   * the dataset. A scoped preview cannot be applied under a different scope.
   */
  public Result process(
      CatalogueDataset dataset,
      String filename,
      byte[] file,
      Mode mode,
      String expectedDigest,
      UUID scopeId) {
    return process(dataset, filename, file, mode, expectedDigest, scopeId, false);
  }

  public Result process(
      CatalogueDataset dataset,
      String filename,
      byte[] file,
      Mode mode,
      String expectedDigest,
      UUID scopeId,
      boolean rootOnly) {
    return process(dataset, filename, file, mode, expectedDigest, scopeId, rootOnly, false);
  }

  public Result process(
      CatalogueDataset dataset,
      String filename,
      byte[] file,
      Mode mode,
      String expectedDigest,
      UUID scopeId,
      boolean rootOnly,
      boolean skipExistingCodes) {
    return process(
        dataset,
        filename,
        file,
        mode,
        expectedDigest,
        scopeId,
        rootOnly,
        skipExistingCodes,
        CatalogueProgress.unobserved());
  }

  Result process(
      CatalogueDataset dataset,
      String filename,
      byte[] file,
      Mode mode,
      String expectedDigest,
      UUID scopeId,
      boolean rootOnly,
      boolean skipExistingCodes,
      CatalogueProgress progress) {
    if (rootOnly && (dataset != CatalogueDataset.UNITS || scopeId != null)) {
      throw new IllegalArgumentException(
          "Select either top-level academic units or a specific parent.");
    }
    boolean byRowCode =
        scopeId == null
            && !rootOnly
            && (dataset == CatalogueDataset.UNITS
                || dataset == CatalogueDataset.PROGRAMMES
                || dataset == CatalogueDataset.MODULES);
    boolean allocations = dataset == CatalogueDataset.PLACEMENTS && scopeId == null;
    if (skipExistingCodes && !byRowCode && !allocations) {
      throw new IllegalArgumentException(
          "Skipping existing codes requires import by parent code or owner code.");
    }
    var errors = new ArrayList<RowIssue>();
    var rows =
        CatalogueFileReader.read(
            filename, file, dataset.template.columns(), byRowCode || allocations ? errors : null);
    progress.start(rows.size(), errors.size());
    String digest = digest(dataset, file, scopeId, rootOnly);
    if (allocations) {
      return transactions.execute(
          status -> {
            if (mode == Mode.PREVIEW) status.setRollbackOnly();
            return processAllocations(
                rows, errors, mode, skipExistingCodes, digest, expectedDigest, progress);
          });
    }
    if (byRowCode) {
      return transactions.execute(
          status -> {
            if (mode == Mode.PREVIEW) status.setRollbackOnly();
            return processByRowCode(
                dataset, rows, errors, mode, skipExistingCodes, digest, expectedDigest, progress);
          });
    }
    if (mode == Mode.APPLY && !digest.equals(expectedDigest))
      throw new IllegalArgumentException("Preview this file and dataset again before importing.");
    return transactions.execute(
        status -> {
          for (var row : rows) {
            try {
              if (rootOnly && row.optional("parentCode") != null) {
                throw new IllegalArgumentException(
                    "parentCode must be blank for top-level academic units.");
              }
              writer.create(dataset, row, scopeId);
              progress.reviewed();
            } catch (IllegalArgumentException | IllegalStateException e) {
              throw new IllegalArgumentException("Row " + row.number() + ": " + e.getMessage(), e);
            } catch (DataIntegrityViolationException e) {
              throw new IllegalStateException(
                  "Row " + row.number() + ": a conflicting record exists. No rows were saved.", e);
            }
          }
          if (mode == Mode.PREVIEW) status.setRollbackOnly();
          return new Result(mode, digest, rows.size(), previewRows(rows), List.of(), List.of());
        });
  }

  private Result processByRowCode(
      CatalogueDataset dataset,
      List<CatalogueRow> rows,
      List<RowIssue> errors,
      Mode mode,
      boolean skipExistingCodes,
      String digest,
      String expectedDigest,
      CatalogueProgress progress) {
    boolean hierarchy = dataset == CatalogueDataset.UNITS;
    String recordName =
        hierarchy ? "Academic unit" : dataset == CatalogueDataset.MODULES ? "Module" : "Programme";
    var skipped = new ArrayList<RowIssue>();
    var pending = new LinkedHashMap<String, CatalogueRow>();
    for (var row : rows) {
      String code = row.text("code").toUpperCase(Locale.ROOT);
      if (code.isEmpty()) {
        errors.add(issue(row, "Enter a code."));
        progress.reviewed();
      } else if (pending.putIfAbsent(code, row) != null) {
        errors.add(issue(row, "This is a duplicate code in the file."));
        progress.reviewed();
      }
    }
    var existing = writer.existingCodes(dataset, pending.keySet());
    for (var iterator = pending.entrySet().iterator(); iterator.hasNext(); ) {
      var entry = iterator.next();
      if (existing.contains(entry.getKey())) {
        var row = entry.getValue();
        (skipExistingCodes ? skipped : errors)
            .add(
                new RowIssue(
                    row.number(), row.text("code"), recordName + " code already exists.", true));
        iterator.remove();
        progress.reviewed();
      }
    }

    digest =
        reviewedDigest(
            digest, skipExistingCodes, skipped, mode, expectedDigest, pending.isEmpty(), errors);

    var ready = new ArrayList<CatalogueRow>();
    if (hierarchy) orderParentsFirst(pending, ready, errors);
    else ready.addAll(pending.values());
    var accepted = new ArrayList<CatalogueRow>();
    for (var row : ready) {
      try {
        if (hierarchy) writer.createHierarchyUnit(row);
        else writer.create(dataset, row, null);
        accepted.add(row);
      } catch (IllegalArgumentException | IllegalStateException invalid) {
        errors.add(issue(row, invalid.getMessage()));
      } catch (DataIntegrityViolationException conflict) {
        throw new IllegalStateException(
            "Row " + row.number() + " conflicts with another record. Preview again.", conflict);
      }
      progress.reviewed();
    }
    errors.sort(Comparator.comparingInt(RowIssue::row));
    if (mode == Mode.APPLY && !errors.isEmpty())
      throw new IllegalArgumentException(
          "Preview again to review the errors. No records were saved.");
    return new Result(
        mode,
        errors.isEmpty() ? digest : "",
        accepted.size(),
        previewRows(accepted),
        errors,
        skipped);
  }

  private Result processAllocations(
      List<CatalogueRow> rows,
      List<RowIssue> errors,
      Mode mode,
      boolean skipExisting,
      String digest,
      String expectedDigest,
      CatalogueProgress progress) {
    var skipped = new ArrayList<RowIssue>();
    var allocations =
        writer.reviewAllocations(rows, errors, skipped, skipExisting, mode == Mode.APPLY, progress);
    errors.sort(Comparator.comparingInt(RowIssue::row));
    var reviewed =
        reviewedDigest(
            digest, skipExisting, skipped, mode, expectedDigest, allocations.isEmpty(), errors);
    if (mode == Mode.APPLY) {
      try {
        writer.allocate(allocations);
      } catch (DataIntegrityViolationException conflict) {
        throw new IllegalStateException(
            "Curriculum allocations changed. Preview again. No records were saved.", conflict);
      }
    }
    return new Result(
        mode,
        errors.isEmpty() ? reviewed : "",
        allocations.size(),
        previewRows(allocations.stream().map(CurriculumAllocationReview.Allocation::row).toList()),
        errors,
        skipped);
  }

  // Bind approval to the file, scope, skip choice and exact set of omitted rows.
  private String reviewedDigest(
      String digest,
      boolean skipExistingCodes,
      List<RowIssue> skipped,
      Mode mode,
      String expectedDigest,
      boolean empty,
      List<RowIssue> errors) {
    if (skipExistingCodes) {
      String selection = digest + "/skip/" + skipped.stream().map(RowIssue::row).toList();
      digest = org.apache.commons.codec.digest.DigestUtils.sha256Hex(selection);
    }
    if (mode == Mode.APPLY && (!digest.equals(expectedDigest) || empty || !errors.isEmpty()))
      throw new IllegalArgumentException("Preview this file again before importing.");
    return digest;
  }

  // Preserve original file order when the worker saves the result pages.
  private static List<Map<String, String>> previewRows(List<CatalogueRow> rows) {
    return rows.stream()
        .sorted(Comparator.comparingInt(CatalogueRow::number))
        .map(
            row -> {
              Map<String, String> cells = new LinkedHashMap<>(row.cells());
              cells.put("rowNumber", Integer.toString(row.number()));
              return cells;
            })
        .toList();
  }

  private static RowIssue issue(CatalogueRow row, String message) {
    return new RowIssue(row.number(), row.text("code"), message, false);
  }

  private static void orderParentsFirst(
      Map<String, CatalogueRow> pending, List<CatalogueRow> rows, List<RowIssue> errors) {
    while (!pending.isEmpty()) {
      int before = pending.size();
      for (var iterator = pending.values().iterator(); iterator.hasNext(); ) {
        CatalogueRow row = iterator.next();
        if (!pending.containsKey(row.text("parentCode").toUpperCase(Locale.ROOT))) {
          rows.add(row);
          iterator.remove();
        }
      }
      if (pending.size() == before) {
        pending
            .values()
            .forEach(row -> errors.add(issue(row, "The parentCode chain contains a cycle.")));
        break;
      }
    }
  }

  private static String digest(
      CatalogueDataset dataset, byte[] bytes, UUID scopeId, boolean rootOnly) {
    String prefixText = dataset.name() + "\n";
    if (rootOnly) prefixText = "ROOT\n" + prefixText;
    else if (scopeId != null) prefixText = "SCOPED\n" + prefixText + scopeId + "\n";
    var prefix = prefixText.getBytes(StandardCharsets.UTF_8);
    var input = Arrays.copyOf(prefix, prefix.length + bytes.length);
    System.arraycopy(bytes, 0, input, prefix.length, bytes.length);
    return HexFormat.of().formatHex(org.apache.commons.codec.digest.DigestUtils.sha256(input));
  }
}
