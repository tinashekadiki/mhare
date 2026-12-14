package zw.ac.uz.emhare.academicsetup.catalogueimport;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Each file is one transaction. Preview exercises the same database constraints and rolls
 * back. @author Tinashe K
 */
@Service
public class CatalogueImportService {
  public enum Mode {
    PREVIEW,
    APPLY
  }

  public record Result(Mode mode, String digest, int rowCount, List<Map<String, String>> sample) {}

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
    var rows = CatalogueFileReader.read(filename, file, dataset.template.columns());
    String digest = digest(dataset, file, scopeId);
    if (mode == Mode.APPLY && !digest.equals(expectedDigest))
      throw new IllegalArgumentException("Preview this file and dataset again before importing.");
    return transactions.execute(
        status -> {
          for (var row : rows) {
            try {
              writer.create(dataset, row, scopeId);
            } catch (IllegalArgumentException | IllegalStateException e) {
              throw new IllegalArgumentException("Row " + row.number() + ": " + e.getMessage(), e);
            } catch (DataIntegrityViolationException e) {
              throw new IllegalStateException(
                  "Row " + row.number() + ": a conflicting record exists. No rows were saved.", e);
            }
          }
          if (mode == Mode.PREVIEW) status.setRollbackOnly();
          return new Result(
              mode, digest, rows.size(), rows.stream().limit(5).map(CatalogueRow::cells).toList());
        });
  }

  private static String digest(CatalogueDataset dataset, byte[] bytes, UUID scopeId) {
    var prefix =
        (scopeId == null
                ? dataset.name() + "\n"
                : "SCOPED\n" + dataset.name() + "\n" + scopeId + "\n")
            .getBytes(StandardCharsets.UTF_8);
    var input = Arrays.copyOf(prefix, prefix.length + bytes.length);
    System.arraycopy(bytes, 0, input, prefix.length, bytes.length);
    return HexFormat.of().formatHex(org.apache.commons.codec.digest.DigestUtils.sha256(input));
  }
}
