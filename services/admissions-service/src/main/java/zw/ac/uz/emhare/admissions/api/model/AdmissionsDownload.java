package zw.ac.uz.emhare.admissions.api.model;

import org.springframework.http.*;
import zw.ac.uz.emhare.admissions.reporting.application.AdmissionsDetailedExport;

/**
 * @author Tinashe K
 */
public final class AdmissionsDownload {
  private AdmissionsDownload() {}

  public static ResponseEntity<byte[]> attachment(AdmissionsDetailedExport file) {
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(file.contentType()))
        .cacheControl(CacheControl.noStore())
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment()
                .filename(file.fileName(), java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toString())
        .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
        .body(file.content());
  }
}
