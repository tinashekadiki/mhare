package zw.ac.uz.emhare.studentrecords.conversion;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zw.ac.uz.emhare.common.admissions.OfferRegistration;
import zw.ac.uz.emhare.studentrecords.conversion.domain.model.StudentNumberReservation;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentNumberReservationRepository;
import zw.ac.uz.emhare.studentrecords.conversion.infrastructure.persistence.StudentProfileRepository;

/**
 * @author Tinashe K
 */
@Service
public class StudentNumberReservations {
  private final StudentProfileRepository students;
  private final StudentNumberReservationRepository reservations;
  private final StudentNumberGenerator generator;

  public StudentNumberReservations(
      StudentProfileRepository students,
      StudentNumberReservationRepository reservations,
      StudentNumberGenerator generator) {
    this.students = students;
    this.reservations = reservations;
    this.generator = generator;
  }

  @Transactional
  public OfferRegistration.Result reserve(OfferRegistration.Request request) {
    reservations.lockApplicant(request.userId());
    var student = students.findByUserIdAndDeletedAtIsNull(request.userId());
    if (student.isPresent()) return new OfferRegistration.Result(student.get().getStudentNumber());
    if (request.previousStudyDeclared()) return new OfferRegistration.Result(null);
    var reservation =
        reservations
            .findByUserId(request.userId())
            .orElseGet(
                () -> {
                  String number =
                      generator.nextStudentNumber(
                          request.applicantCategoryCode(), request.cohortYear());
                  return reservations.saveAndFlush(
                      new StudentNumberReservation(request.userId(), request.offerId(), number));
                });
    return new OfferRegistration.Result(reservation.getStudentNumber());
  }
}
