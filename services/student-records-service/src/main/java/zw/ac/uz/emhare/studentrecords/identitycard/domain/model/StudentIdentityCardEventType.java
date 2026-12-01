package zw.ac.uz.emhare.studentrecords.identitycard.domain.model;

/** Semantic identity-card lifecycle actions retained independently of status. @author Tinashe K */
public enum StudentIdentityCardEventType {
  REQUEST,
  GENERATION,
  ISSUE,
  REPRINT,
  REPLACEMENT,
  LOSS,
  THEFT,
  EXPIRY,
  CANCELLATION,
  FAILURE
}
