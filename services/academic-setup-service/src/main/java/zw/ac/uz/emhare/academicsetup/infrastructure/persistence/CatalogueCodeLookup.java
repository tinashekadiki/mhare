package zw.ac.uz.emhare.academicsetup.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import zw.ac.uz.emhare.academicsetup.domain.model.*;

/** Natural keys used by staff catalogue files. @author Tinashe K */
@Repository
public class CatalogueCodeLookup {
  private final EntityManager entities;

  public CatalogueCodeLookup(EntityManager entities) {
    this.entities = entities;
  }

  public UUID byCode(Class<?> entity, String code) {
    return entities
        .createQuery(
            "select e.id from " + entity.getSimpleName() + " e where upper(e.code)=upper(:code)",
            UUID.class)
        .setParameter("code", code)
        .getResultList()
        .stream()
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "Unknown " + entity.getSimpleName() + " code: " + code));
  }

  public UUID draftVersion(String programme, String version) {
    return entities
        .createQuery(
            "select v.id from ProgrammeVersion v where upper(v.programme.code)=upper(:programme) and upper(v.versionCode)=upper(:version) and v.status=:draft",
            UUID.class)
        .setParameter("programme", programme)
        .setParameter("version", version)
        .setParameter("draft", ProgrammeVersionStatus.DRAFT)
        .getResultList()
        .stream()
        .findFirst()
        .orElseThrow(
            () ->
                new IllegalArgumentException(
                    "No draft curriculum version "
                        + version
                        + " for programme "
                        + programme
                        + "."));
  }
}
