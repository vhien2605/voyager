package vt.voyager.notification_service.domain.aggregate;

/** Thứ có định danh của chính nó. */
public interface Entity<I> {
  I id();
}
