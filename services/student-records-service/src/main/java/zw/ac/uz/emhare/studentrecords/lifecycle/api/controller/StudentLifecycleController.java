package zw.ac.uz.emhare.studentrecords.lifecycle.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentStatus;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;
import zw.ac.uz.emhare.studentrecords.lifecycle.StudentLifecycleRequestSummary;
import zw.ac.uz.emhare.studentrecords.lifecycle.StudentLifecycleService;
import zw.ac.uz.emhare.studentrecords.lifecycle.StudentProfileSummary;

/**
 * @author Tinashe K
 */
@RestController
@RequestMapping("/api/student-records/students")
public class StudentLifecycleController {
  private static final int MAXIMUM_PAGE_SIZE = 100;
  private final StudentLifecycleService lifecycleService;
  private final EmhareCurrentUserResolver currentUserResolver;

  public StudentLifecycleController(
      StudentLifecycleService lifecycleService, EmhareCurrentUserResolver currentUserResolver) {
    this.lifecycleService = lifecycleService;
    this.currentUserResolver = currentUserResolver;
  }

  @GetMapping
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_PROFILE_READ')")
  public Page<StudentProfileSummary> students(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
    return lifecycleService.listStudents(PageRequest.of(nonNegative(page), pageSize(size)));
  }

  @GetMapping("/{studentId}")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_PROFILE_READ')")
  public StudentProfileSummary student(@PathVariable UUID studentId) {
    return lifecycleService.student(studentId);
  }

  @GetMapping("/lifecycle-requests/pending")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_LIFECYCLE_APPROVE')")
  public Page<StudentLifecycleRequestSummary> pendingRequests(
      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
    return lifecycleService.pendingRequests(PageRequest.of(nonNegative(page), pageSize(size)));
  }

  @GetMapping("/{studentId}/lifecycle-requests")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_PROFILE_READ')")
  public Page<StudentLifecycleRequestSummary> studentRequests(
      @PathVariable UUID studentId,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "25") int size) {
    return lifecycleService.studentRequests(
        studentId, PageRequest.of(nonNegative(page), pageSize(size)));
  }

  @PostMapping("/{studentId}/lifecycle-requests/status")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_LIFECYCLE_REQUEST')")
  public StudentLifecycleRequestSummary requestStatusChange(
      Authentication authentication,
      @PathVariable UUID studentId,
      @Valid @RequestBody StatusChangeRequest request) {
    return lifecycleService.requestStatusChange(
        studentId,
        request.requestedStatus(),
        request.effectiveFrom(),
        request.effectiveUntil(),
        request.reason(),
        actor(authentication));
  }

  @PostMapping("/{studentId}/lifecycle-requests/type")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_LIFECYCLE_REQUEST')")
  public StudentLifecycleRequestSummary requestStudentTypeChange(
      Authentication authentication,
      @PathVariable UUID studentId,
      @Valid @RequestBody StudentTypeChangeRequest request) {
    return lifecycleService.requestStudentTypeChange(
        studentId, request.requestedStudentType(), request.reason(), actor(authentication));
  }

  @PostMapping("/lifecycle-requests/{requestId}/approve")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_LIFECYCLE_APPROVE')")
  public StudentLifecycleRequestSummary approve(
      Authentication authentication,
      @PathVariable UUID requestId,
      @Valid @RequestBody LifecycleDecisionRequest request) {
    return lifecycleService.approve(
        requestId, request.reason(), request.expectedVersion(), actor(authentication));
  }

  @PostMapping("/lifecycle-requests/{requestId}/reject")
  @PreAuthorize("@studentRecordsRbac.has(authentication, 'STUDENT_RECORDS_LIFECYCLE_APPROVE')")
  public StudentLifecycleRequestSummary reject(
      Authentication authentication,
      @PathVariable UUID requestId,
      @Valid @RequestBody LifecycleDecisionRequest request) {
    return lifecycleService.reject(
        requestId, request.reason(), request.expectedVersion(), actor(authentication));
  }

  private UUID actor(Authentication authentication) {
    return currentUserResolver
        .fromAuthentication(authentication)
        .orElseThrow(() -> new IllegalStateException("Authenticated user is required."))
        .auditUserId();
  }

  private static int nonNegative(int value) {
    return Math.max(0, value);
  }

  private static int pageSize(int value) {
    return Math.max(1, Math.min(value, MAXIMUM_PAGE_SIZE));
  }

  public record StatusChangeRequest(
      @NotNull StudentStatus requestedStatus,
      LocalDate effectiveFrom,
      LocalDate effectiveUntil,
      @NotBlank String reason) {}

  public record StudentTypeChangeRequest(
      @NotNull StudentType requestedStudentType, @NotBlank String reason) {}

  public record LifecycleDecisionRequest(
      @NotBlank String reason, @PositiveOrZero long expectedVersion) {}
}
