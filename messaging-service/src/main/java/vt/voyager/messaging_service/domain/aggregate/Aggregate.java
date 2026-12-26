package vt.voyager.messaging_service.domain.aggregate;

/** Entity được lưu và lấy ra qua repository của riêng nó. */
public interface Aggregate<I> extends Entity<I> {}
