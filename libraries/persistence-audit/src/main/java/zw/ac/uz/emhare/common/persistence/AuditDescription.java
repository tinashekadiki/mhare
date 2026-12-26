package zw.ac.uz.emhare.common.persistence;

/**
 * Describes routine activity without attributing invented evidence to the operator. @author Tinashe
 * K
 */
public final class AuditDescription {
  private AuditDescription() {}

  public static String routine(String supplied, String action) {
    return supplied == null || supplied.isBlank() ? "Automatic: " + action : supplied.strip();
  }

  public static String change(String supplied, String action, boolean exceptional) {
    if (exceptional && (supplied == null || supplied.strip().length() < 10)) {
      throw new IllegalArgumentException("Explain this decision in at least 10 characters.");
    }
    return routine(supplied, action);
  }
}
