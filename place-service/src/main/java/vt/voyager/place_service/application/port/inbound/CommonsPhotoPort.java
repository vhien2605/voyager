package vt.voyager.place_service.application.port.inbound;

/** Một lượt CommonsPhotoResolver; {@code true} khi đã gửi một lô tới Commons. */
public interface CommonsPhotoPort {
  boolean runOnce();
}
