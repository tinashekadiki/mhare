package zw.ac.uz.emhare.examstimetabling.setup;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.persistence.CampusRegister;
import zw.ac.uz.emhare.examstimetabling.setup.api.model.ExamSetupApiModels.*;
import zw.ac.uz.emhare.examstimetabling.setup.domain.model.*;

/**
 * @author Tinashe K
 */
@Service
@Transactional(readOnly = true)
public class ExamSetupRegister {
  private final EntityManager manager;
  private final ExamSetupService service;

  public ExamSetupRegister(EntityManager manager, ExamSetupService service) {
    this.manager = manager;
    this.service = service;
  }

  public Map<String, Map<String, Long>> summary(Map<String, String> params) {
    var result = new LinkedHashMap<String, Map<String, Long>>();
    for (String resource : List.of("venueTypes", "venues", "sessions", "requirements"))
      result.put(resource, query(resource, params).totals());
    return result;
  }

  public CampusRegister.Page page(String resource, Map<String, String> params, boolean lookup) {
    return query(resource, params).page(lookup);
  }

  private CampusRegister<?> query(String resource, Map<String, String> params) {
    if ((resource.equals("slots") || resource.equals("availability"))
        && !params.containsKey("parentId"))
      throw new IllegalArgumentException("Select a parent record.");
    return switch (resource) {
      case "venueTypes" ->
          new CampusRegister<ExamVenueType>(
                  manager, params, ExamVenueType.class, service::view, "r.code")
              .columns("code", "name", "description")
              .column("active", "case when r.active=true then 'Active' else 'Inactive' end")
              .lookup("r.active=true", "code", "name", "active")
              .column("status", "case when r.active=true then 'Active' else 'Inactive' end");
      case "venues" ->
          new CampusRegister<ExamVenue>(
                  manager,
                  params,
                  ExamVenue.class,
                  item ->
                      new VenueSummary(
                          item.getId(),
                          item.getVenueType().getId(),
                          item.getVenueType().getCode(),
                          item.getCode(),
                          item.getName(),
                          item.getCampusName(),
                          item.getBuildingName(),
                          item.getRoomName(),
                          item.getExaminationCapacity(),
                          item.getAccessibilityNotes(),
                          item.isActive(),
                          item.getVersion(),
                          List.of()),
                  "r.code")
              .columns("code", "name", "campusName", "examinationCapacity")
              .restrict("r.active=true")
              .metric("capacity", "coalesce(sum(r.examinationCapacity),0)");
      case "sessions" ->
          new CampusRegister<ExamSession>(
                  manager,
                  params,
                  ExamSession.class,
                  item ->
                      new SessionSummary(
                          item.getId(),
                          item.getAcademicPeriodId(),
                          item.getAcademicPeriodCode(),
                          item.getCode(),
                          item.getName(),
                          item.getAssessmentType(),
                          item.getStartsOn(),
                          item.getEndsOn(),
                          item.getStatus(),
                          item.getApprovedByUserId(),
                          item.getApprovedAt(),
                          item.getApprovalReason(),
                          item.getVersion(),
                          List.of()),
                  "r.startsOn desc")
              .columns("code", "name", "academicPeriodCode", "status", "startsOn", "endsOn")
              .period("r.academicPeriodId")
              .metric("approved", "count(case when r.status='APPROVED' then 1 end)");
      case "requirements" ->
          new CampusRegister<ModuleExamRequirement>(
                  manager,
                  params,
                  ModuleExamRequirement.class,
                  service::view,
                  "r.moduleCode, r.requirementVersion desc")
              .columns("moduleCode", "moduleName", "status", "requirementVersion")
              .period("r.academicPeriodId")
              .metric("approved", "count(case when r.status='APPROVED' then 1 end)");
      case "slots" ->
          new CampusRegister<ExamSessionSlot>(
                  manager,
                  params,
                  ExamSessionSlot.class,
                  s -> new SlotSummary(s.getId(), s.getCode(), s.getStartsAt(), s.getEndsAt()),
                  "r.startsAt")
              .columns("code", "startsAt", "endsAt")
              .restrict("r.examSession.id=:parentId")
              .scope("parentId", "1=1", UUID::fromString);
      case "availability" ->
          new CampusRegister<ExamVenueAvailabilityWindow>(
                  manager,
                  params,
                  ExamVenueAvailabilityWindow.class,
                  a ->
                      new AvailabilitySummary(
                          a.getId(), a.getAvailableFrom(), a.getAvailableUntil(), a.getNotes()),
                  "r.availableFrom")
              .columns("availableFrom", "availableUntil", "notes")
              .restrict("r.venue.id=:parentId")
              .scope("parentId", "1=1", UUID::fromString);

      default -> throw new IllegalArgumentException("Unknown register: " + resource);
    };
  }
}
