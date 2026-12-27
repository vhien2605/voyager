package vt.voyager.trip_service.domain.exception;

/** Trip không có, hoặc người gọi không phải thành viên (NFR-002: không lộ Trip). */
public class TripNotFoundException extends NotFoundException {
  public TripNotFoundException() {
    super("TRIP_NOT_FOUND");
  }
}
