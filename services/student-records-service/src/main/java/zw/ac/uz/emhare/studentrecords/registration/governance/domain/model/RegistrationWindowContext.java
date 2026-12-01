package zw.ac.uz.emhare.studentrecords.registration.governance.domain.model;

import java.util.UUID;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentType;

/** Facts used to select the most specific applicable registration policy. @author Tinashe K */
public record RegistrationWindowContext(
    UUID academicPeriodId,
    UUID programmeLevelId,
    UUID academicUnitId,
    UUID programmeId,
    StudentType studentType,
    int studyStage) {}
