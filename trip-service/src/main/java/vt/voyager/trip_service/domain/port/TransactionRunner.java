package vt.voyager.trip_service.domain.port;

import java.util.function.Supplier;

/** Chạy một khối trong một transaction DB; lỗi thì rollback toàn bộ khối. */
public interface TransactionRunner {
  <T> T inTransaction(Supplier<T> work);
}
