package vt.voyager.place_service.domain.event;

/** Việc đã xảy ra hoặc yêu cầu gửi service khác; record cài đặt chỉ mang mã. */
public interface DomainEvent {
  /** Routing key trên exchange của service, ví dụ {@code review.removed}. */
  String type();
}
