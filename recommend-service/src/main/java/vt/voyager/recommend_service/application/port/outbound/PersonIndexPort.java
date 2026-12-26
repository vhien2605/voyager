package vt.voyager.recommend_service.application.port.outbound;

/** Chính chỉ mục người, không phải nội dung của nó. */
public interface PersonIndexPort {

  boolean exists();

  void create();
}
