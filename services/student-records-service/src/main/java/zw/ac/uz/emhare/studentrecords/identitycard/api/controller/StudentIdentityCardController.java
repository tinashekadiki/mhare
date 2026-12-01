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
import zw.ac.uz.emhare.studentrecords.identitycard.StudentIdentityCardService;
import zw.ac.uz.emhare.studentrecords.identitycard.StudentIdentityCardSummary;
import zw.ac.uz.emhare.studentrecords.identitycard.domain.model.StudentIdentityCardStatus;
import zw.ac.uz.emhare.studentrecords.integration.CoreIdentityClient;

/**
 * @author Tinashe K
 */
@RestController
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

  @GetMapping("/mine")
  @PreAuthorize("hasAuthority('ROLE_student')")
  public List<StudentIdentityCardSummary> mine(Authentication authentication) {
    return cardService.listForUser(coreIdentityClient.syncCurrentUserId(authentication));
  }

  @PostMapping("/mine")
  @PreAuthorize("hasAuthority('ROLE_student')")
  public StudentIdentityCardSummary requestMine(
      Authentication authentication, @Valid @RequestBody IdentityCardRequest request) {
    return cardService.requestForUser(
        coreIdentityClient.syncCurrentUserId(authentication), request.reason());
  }

  @PostMapping("/mine/{cardId}/unavailable")
  @PreAuthorize("hasAuthority('ROLE_student')")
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

  @GetMapping
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_ID_CARD_MANAGE')")
  public List<StudentIdentityCardSummary> all() {
    return cardService.listAll();
  }

  @PostMapping("/students/{studentId}")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_ID_CARD_MANAGE')")
  public StudentIdentityCardSummary requestForStudent(
      Authentication authentication,
      @PathVariable UUID studentId,
      @Valid @RequestBody IdentityCardRequest request) {
    return cardService.requestForStudent(studentId, request.reason(), actor(authentication));
  }

  @PostMapping("/{cardId}/cancel")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_ID_CARD_MANAGE')")
  public StudentIdentityCardSummary cancel(
      Authentication authentication,
      @PathVariable UUID cardId,
      @Valid @RequestBody IdentityCardRequest request) {
    return cardService.cancel(cardId, request.reason(), actor(authentication));
  }

  @PostMapping("/{cardId}/reprint")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_ID_CARD_MANAGE')")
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
