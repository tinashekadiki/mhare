package zw.ac.uz.emhare.documentsreporting.document;

import java.util.UUID;

/** Loads a verified student portrait owned by the cardholder. @author Tinashe K */
public interface StudentIdentityCardPhotoLoader {
  byte[] load(UUID photoDocumentId, UUID studentId);
}
