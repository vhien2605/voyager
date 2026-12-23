package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import vt.voyager.user_service.domain.port.PairLockPort;
import vt.voyager.user_service.domain.value.UserId;

/** Hai cặp khác nhau trùng mã băm thì chỉ phải chờ nhau, không sai. */
@Component
@RequiredArgsConstructor
public class PairLockAdapter implements PairLockPort {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public void lock(UserId one, UserId other) {
    jdbc.query(
        "select pg_advisory_xact_lock(hashtextextended("
            + "least(:one::uuid, :other::uuid)::text"
            + " || greatest(:one::uuid, :other::uuid)::text, 0))",
        Map.of("one", one.value(), "other", other.value()),
        row -> {});
  }
}
