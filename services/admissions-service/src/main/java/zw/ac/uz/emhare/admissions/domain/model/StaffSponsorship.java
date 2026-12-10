package zw.ac.uz.emhare.admissions.domain.model;

import jakarta.validation.constraints.Size;

/** Applicant declarations about University employment and sponsorship. @author Tinashe K */
public record StaffSponsorship(
    Boolean staffMember,
    Boolean staffDependant,
    @Size(max = 50) String employeeNumber,
    @Size(max = 100) String relationship) {

  public StaffSponsorship {
    employeeNumber = normalized(employeeNumber);
    relationship = normalized(relationship);
  }

  void validateDeclaration() {
    if ((Boolean.TRUE.equals(staffMember) || Boolean.TRUE.equals(staffDependant))
        && employeeNumber == null)
      throw new IllegalArgumentException("Enter the staff employment code number.");
    if (Boolean.TRUE.equals(staffDependant) && relationship == null)
      throw new IllegalArgumentException("Enter the applicant’s relationship to the staff member.");
    if (!Boolean.TRUE.equals(staffDependant) && relationship != null)
      throw new IllegalArgumentException(
          "Declare the staff-dependant relationship before recording its details.");
    if (!Boolean.TRUE.equals(staffMember)
        && !Boolean.TRUE.equals(staffDependant)
        && employeeNumber != null)
      throw new IllegalArgumentException(
          "Declare University employment or dependency before recording an employment code.");
  }

  private static String normalized(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
