package zw.ac.uz.emhare.coreidentity.rbac;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import jakarta.persistence.EntityManager;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import zw.ac.uz.emhare.common.persistence.RegisterReader;
import zw.ac.uz.emhare.coreidentity.api.controller.CoreAccessRegisterController;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.*;

/**
 * @author Tinashe K
 */
class CoreAccessRegisterTest {
  private final RegisterReader reader = mock(RegisterReader.class);
  private final EntityManager manager = mock(EntityManager.class);
  private final CoreAccessRegisterController controller =
      new CoreAccessRegisterController(new CoreAccessRegister(reader, manager));
  private final UUID id = UUID.randomUUID();

  @Test
  void rejectsOversizedApplicantSelectionsBeforeQuerying() {
    var tooMany = String.join(",", Collections.nCopies(101, "MR"));
    assertThatThrownBy(
            () ->
                controller.applicantOptions(
                    CoreAccessRegister.ApplicantDataset.TITLES, Map.of("ids", tooMany)))
        .isInstanceOf(IllegalArgumentException.class);
    verifyNoInteractions(reader);
  }

  @Test
  void pagesRoleAndReferenceRecordsUsingUserProvidedCriteria() {
    var params =
        Map.of("page", "2", "size", "10", "search", "reg", "sort", "name", "filter.code", "abc");
    var page = PageRequest.of(2, 10);
    when(reader.read(
            any(),
            contains("deletedAt is null"),
            eq(Map.of()),
            anyMap(),
            anyString(),
            eq(params),
            eq(page)))
        .thenReturn(new PageImpl<>(List.of(), page, 45));
    assertThat(controller.roles(params).totalElements()).isEqualTo(45);
    assertThat(controller.permissions(params).totalElements()).isEqualTo(45);
    assertThat(controller.lookupSets(params).totalElements()).isEqualTo(45);
    assertThat(controller.countries(params).totalElements()).isEqualTo(45);
  }

  @Test
  void countryLookupRetainsUuidAndIsoCodeValuesAndDoesNotExposeDeletedCountries() {
    var country = new Country("ZW", "ZWE", "Zimbabwe", "Zimbabwean");
    ReflectionTestUtils.setField(country, "id", id);
    when(reader.read(
            eq(Country.class),
            contains("r.deletedAt is null"),
            anyMap(),
            anyMap(),
            anyString(),
            anyMap(),
            eq(PageRequest.of(0, 25))))
        .thenReturn(new PageImpl<>(List.of(country)));
    assertThat(
            controller
                .countryOptions(Map.of("ids", id.toString(), "deleted", "true", "iso3Code", "ZWE"))
                .items()
                .getFirst()
                .id())
        .isEqualTo(id.toString());
    assertThat(
            controller
                .countryOptions(Map.of("byCode", "true", "ids", "ZW", "iso2Code", "ZW"))
                .items()
                .getFirst()
                .id())
        .isEqualTo("ZW");
    verifyNoInteractions(manager);
  }

  @Test
  void parentScopesAndHydrationAreBounded() {
    when(reader.read(any(), anyString(), anyMap(), anyMap(), anyString(), anyMap(), any()))
        .thenReturn(new PageImpl<>(List.of()));
    controller.grants(Map.of("roleId", id.toString()));
    controller.assignments(Map.of("userId", id.toString(), "current", "true"));
    controller.lookupValues(Map.of("lookupSetId", id.toString()));
    controller.roles(Map.of("ids", id.toString()));
    controller.permissions(Map.of("id", id.toString()));
    verify(reader)
        .read(
            eq(RolePermission.class),
            contains("r.role.id = :roleId"),
            eq(Map.of("roleId", id)),
            anyMap(),
            anyString(),
            anyMap(),
            any());
    verify(reader)
        .read(
            eq(UserRoleAssignment.class),
            contains("r.endsAt is null"),
            eq(Map.of("userId", id)),
            anyMap(),
            anyString(),
            anyMap(),
            any());
    assertThatThrownBy(() -> controller.grants(Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> controller.assignments(Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> controller.lookupValues(Map.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> controller.roles(Map.of("ids", "id,".repeat(101))))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> controller.roles(Map.of("size", "101")))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
