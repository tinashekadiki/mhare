package zw.ac.uz.emhare.admissions.api.controller;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import zw.ac.uz.emhare.common.security.permission.DeclaresPermissions;

/** Includes archived references when checking permanent removal. @author Tinashe K */
@RestController
public class AcademicUnitUsageController {
  private final JdbcClient database;

  public AcademicUnitUsageController(JdbcClient database) {
    this.database = database;
  }

  @PreAuthorize("hasAuthority('PERM_ACADEMIC_SETUP_UNIT_DELETE')")
  @DeclaresPermissions(existingOnly = true, value = "ACADEMIC_SETUP_UNIT_DELETE")
  @GetMapping("/api/admissions/academic-unit-usage/{id}")
  public boolean referenced(@PathVariable UUID id) {
    return database
        .sql(
            """
select exists (
  select 1 from academic_reviews where owning_academic_unit_id = :id
     or recommendation_academic_unit_id = :id
     or strpos(cast(hierarchy_path_json as text), cast(:id as text)) > 0
  union all select 1 from academic_review_assignments where owning_academic_unit_id = :id
     or recommendation_academic_unit_id = :id
     or strpos(cast(hierarchy_path_json as text), cast(:id as text)) > 0
  union all select 1 from application_programme_choices where owning_academic_unit_id = :id
  union all select 1 from application_programme_option_snapshots where owning_academic_unit_id = :id
)
""")
        .param("id", id)
        .query(Boolean.class)
        .single();
  }
}
