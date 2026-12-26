package vt.voyager.place_service.domain.port;

import java.util.function.Supplier;

/** Chạy một khối trong một transaction DB; lỗi thì rollback toàn bộ khối (ADR-010). */
public interface TransactionRunner {
  <T> T inTransaction(Supplier<T> work);

  default void run(Runnable work) {
    inTransaction(
        () -> {
          work.run();
          return null;
        });
  }
}
