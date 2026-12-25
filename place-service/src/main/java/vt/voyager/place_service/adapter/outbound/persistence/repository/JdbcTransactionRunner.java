package vt.voyager.place_service.adapter.outbound.persistence.repository;

import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.place_service.domain.port.TransactionRunner;

/** {@link TransactionRunner} bằng {@link TransactionTemplate} của Spring. */
@Component
public class JdbcTransactionRunner implements TransactionRunner {
  private final TransactionTemplate template;

  public JdbcTransactionRunner(TransactionTemplate template) {
    this.template = template;
  }

  @Override
  public <T> T inTransaction(Supplier<T> work) {
    return template.execute(status -> work.get());
  }
}
