package zw.ac.uz.emhare.studentrecords.conversion.api.model;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * @author Tinashe K
 */
public record StudentContactUpdateRequest(
    String primaryPhone,
    String postalAddress,
    String residentialAddress,
    String emergencyContactName,
    String emergencyContactRelationship,
    String emergencyContactPhone,
    @Email String emergencyContactEmail,
    String nextOfKinName,
    String nextOfKinRelationship,
    String nextOfKinPhone,
    @Email String nextOfKinEmail,
    String nextOfKinAddress,
    String medicalInformation,
    @NotNull @PositiveOrZero Long expectedVersion) {}
