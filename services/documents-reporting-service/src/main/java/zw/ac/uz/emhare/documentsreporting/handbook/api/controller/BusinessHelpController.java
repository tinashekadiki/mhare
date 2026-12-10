package zw.ac.uz.emhare.documentsreporting.handbook.api.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import zw.ac.uz.emhare.common.security.permission.PublicEndpoint;
import zw.ac.uz.emhare.documentsreporting.handbook.BusinessHelpLibrary;

/** Delivers authenticated guide content without issuing public download links. @author Tinashe K */
@RestController
@RequestMapping("/api/documents/business-help")
public class BusinessHelpController {
  private final BusinessHelpLibrary library;

  public BusinessHelpController(BusinessHelpLibrary library) {
    this.library = library;
  }

  @PreAuthorize("isAuthenticated()")
  @PublicEndpoint(
      "Every guide requires sign-in. Staff guides also require Core operational access.")
  @GetMapping("/{audience}/{*file}")
  public ResponseEntity<byte[]> read(
      @PathVariable String audience, @PathVariable String file, Authentication authentication)
      throws java.io.IOException {
    var asset = library.read(audience, file, authentication);
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .contentType(asset.mediaType())
        .header("X-Content-Type-Options", "nosniff")
        .header("Content-Security-Policy", "sandbox; default-src 'none'")
        .body(asset.contents());
  }
}
