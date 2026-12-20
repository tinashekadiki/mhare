package zw.ac.uz.emhare.studentrecords.identitycard.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.common.security.permission.PermissionGroup;
import zw.ac.uz.emhare.common.security.permission.PermissionRisk;
import zw.ac.uz.emhare.common.security.permission.RequiresPermission;
import zw.ac.uz.emhare.common.security.permission.SelfServiceEndpoint;
import zw.ac.uz.emhare.studentrecords.identitycard.StudentIdentityCardService;
import zw.ac.uz.emhare.studentrecords.identitycard.StudentIdentityCardSummary;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCardStatus;
import zw.ac.uz.emhare.studentrecords.integration.CoreIdentityClient;

/**
 * @author Tinashe K
 */
@RestController
@PermissionGroup(code = "STUDENT_RECORDS_IDENTITY_CARDS", name = "Student identity cards")
@RequestMapping("/api/student-records/identity-cards")
public class StudentIdentityCardController {
  private final StudentIdentityCardService cardService;
  private final CoreIdentityClient coreIdentityClient;
  private final EmhareCurrentUserResolver currentUserResolver;

  public StudentIdentityCardController(
      StudentIdentityCardService cardService,
      CoreIdentityClient coreIdentityClient,
      EmhareCurrentUserResolver currentUserResolver) {
    this.cardService = cardService;
    this.coreIdentityClient = coreIdentityClient;
    this.currentUserResolver = currentUserResolver;
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @GetMapping("/mine")
  public List<StudentIdentityCardSummary> mine(Authentication authentication) {
    return cardService.listForUser(coreIdentityClient.syncCurrentUserId(authentication));
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @PostMapping("/mine")
  public StudentIdentityCardSummary requestMine(
      Authentication authentication, @Valid @RequestBody IdentityCardRequest request) {
    return cardService.requestForUser(
        coreIdentityClient.syncCurrentUserId(authentication), request.reason());
  }

  @PreAuthorize("hasAuthority('ROLE_student')")
  @SelfServiceEndpoint
  @PostMapping("/mine/{cardId}/unavailable")
  public StudentIdentityCardSummary reportMineUnavailable(
      Authentication authentication,
      @PathVariable UUID cardId,
      @Valid @RequestBody UnavailableCardRequest request) {
    return cardService.reportUnavailableForUser(
        coreIdentityClient.syncCurrentUserId(authentication),
        cardId,
        request.status(),
        request.reason());
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_ID_CARD_MANAGE",
      name = "Student records id card manage",
      risk = PermissionRisk.ELEVATED)
  @GetMapping("/students/{studentId}/latest")
  public List<StudentIdentityCardSummary> latest(@PathVariable UUID studentId) {
    return cardService.latest(studentId);
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_ID_CARD_MANAGE",
      name = "Student records id card manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/students/{studentId}")
  public StudentIdentityCardSummary requestForStudent(
      Authentication authentication,
      @PathVariable UUID studentId,
      @Valid @RequestBody IdentityCardRequest request) {
    return cardService.requestForStudent(studentId, request.reason(), actor(authentication));
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_ID_CARD_MANAGE",
      name = "Student records id card manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/{cardId}/cancel")
  public StudentIdentityCardSummary cancel(
      Authentication authentication,
      @PathVariable UUID cardId,
      @Valid @RequestBody IdentityCardRequest request) {
    return cardService.cancel(cardId, request.reason(), actor(authentication));
  }

  @RequiresPermission(
      value = "STUDENT_RECORDS_ID_CARD_MANAGE",
      name = "Student records id card manage",
      risk = PermissionRisk.ELEVATED)
  @PostMapping("/{cardId}/reprint")
  public StudentIdentityCardSummary reprint(
      Authentication authentication,
      @PathVariable UUID cardId,
      @Valid @RequestBody IdentityCardRequest request) {
    return cardService.recordReprint(cardId, request.reason(), actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }

  public record IdentityCardRequest(@NotBlank String reason) {}

  public record UnavailableCardRequest(
      @NotNull StudentIdentityCardStatus status, @NotBlank String reason) {}
}
