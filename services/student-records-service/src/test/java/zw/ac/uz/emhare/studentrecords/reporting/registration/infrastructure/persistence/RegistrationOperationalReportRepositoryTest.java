package zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import zw.ac.uz.emhare.studentrecords.reporting.registration.domain.model.RegistrationReportType;
import zw.ac.uz.emhare.studentrecords.reporting.registration.infrastructure.persistence.RegistrationOperationalReportRepository.ReportScope;

/** Regression coverage for typed PostgreSQL report parameters. @author Tinashe K */
class RegistrationOperationalReportRepositoryTest {

  @Test
  void bindsReportArgumentsAndSqlTypesBeforeTheRowMapper() throws Exception {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    when(jdbc.queryForObject(anyString(), any(Object[].class), any(int[].class), eq(Long.class)))
        .thenReturn(1L);
    when(jdbc.query(anyString(), any(Object[].class), any(int[].class), any(RowMapper.class)))
        .thenAnswer(
            invocation -> {
              @SuppressWarnings("unchecked")
              RowMapper<java.util.Map<String, String>> mapper = invocation.getArgument(3);
              ResultSet resultSet = mock(ResultSet.class);
              when(resultSet.getObject(1)).thenReturn("REG-001");
              return List.of(mapper.mapRow(resultSet, 0));
            });

    var repository = new RegistrationOperationalReportRepository(jdbc);
    var result =
        repository.query(
            RegistrationReportType.REGISTRATION_PROGRESS,
            new ReportScope(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), null),
            0,
            50);

    assertEquals(1, result.totalElements());
    assertEquals("REG-001", result.rows().getFirst().get("Registration number"));
    verify(jdbc).query(anyString(), any(Object[].class), any(int[].class), any(RowMapper.class));
  }
}
