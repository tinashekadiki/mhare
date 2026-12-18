package zw.ac.uz.emhare.coreidentity.api.controller;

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
  @GetMapping("/api/core/academic-unit-usage/{id}")
  public boolean referenced(@PathVariable UUID id) {
    return database
        .sql(
            """
select exists (
  select 1 from user_role_assignments where academic_unit_id = :id
  union all select 1 from workflow_tasks where academic_unit_id = :id
  union all select 1 from authorization_assignments where scope_bindings ->> 'academic_unit' = cast(:id as text)
)
""")
        .param("id", id)
        .query(Boolean.class)
        .single();
  }
}
