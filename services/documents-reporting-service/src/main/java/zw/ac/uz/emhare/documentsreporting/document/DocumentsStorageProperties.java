package zw.ac.uz.emhare.documentsreporting.document;

import java.net.URL;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * @author Tinashe K
 */
@ConfigurationProperties(prefix = "emhare.documents.storage")
public record DocumentsStorageProperties(
    String endpoint,
    String region,
    String accessKey,
    String secretKey,
    String bucket,
    boolean pathStyleAccess,
    long downloadUrlValiditySeconds,
    long maximumUploadBytes,
    String publicDownloadBaseUrl) {
  @ConstructorBinding
  public DocumentsStorageProperties {}

  public DocumentsStorageProperties(
      String endpoint,
      String region,
      String accessKey,
      String secretKey,
      String bucket,
      boolean pathStyleAccess,
      long downloadUrlValiditySeconds,
      long maximumUploadBytes) {
    this(
        endpoint,
        region,
        accessKey,
        secretKey,
        bucket,
        pathStyleAccess,
        downloadUrlValiditySeconds,
        maximumUploadBytes,
        null);
  }

  public String downloadUrl(URL signedUrl) {
    if (publicDownloadBaseUrl == null || publicDownloadBaseUrl.isBlank()) {
      return signedUrl.toString();
    }
    return publicDownloadBaseUrl.replaceFirst("/$", "") + signedUrl.getFile();
  }
}
