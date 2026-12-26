package vt.voyager.place_service.domain.exception;

public class PlaceNotFoundException extends RuntimeException {
  public PlaceNotFoundException() {
    super("Không tìm thấy địa điểm");
  }
}
