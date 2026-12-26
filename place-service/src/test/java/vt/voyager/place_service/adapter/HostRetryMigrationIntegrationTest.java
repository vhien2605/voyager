package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.PlaceWriteRepository;
import vt.voyager.place_service.domain.value.PlaceId;

/**
 * Phase Test place-coverage (2026-12-26): trước bản sửa, ảnh thật của Commons bị từ chối {@code
 * HOST} vì ảnh nhỏ nằm ở {@code thumb.wikimedia.org}. V13 đưa các ứng viên đó về {@code PENDING}
 * một lần; lý do từ chối khác giữ nguyên.
 */
class HostRetryMigrationIntegrationTest extends IngestTestSupport {
  static final PlaceId PLACE = new PlaceId(UUID.fromString("7e570000-0000-4000-8000-0000000000d1"));

  @Autowired Flyway flyway;
  @Autowired PlaceWriteRepository places;
  @Autowired TransactionRunner tx;

  @Test
  void v13RequeuesHostRejectionsOnly() {
    flyway.clean();
    Flyway.configure().configuration(flyway.getConfiguration()).target("12").load().migrate();
    tx.run(() -> places.insertPlace(PLACE, "Thanh dia My Son", "DA_NANG", null, LocalDate.of(2026, 12, 26)));
    insert("host.jpg", "REJECTED", "HOST", 3);
    insert("licence.jpg", "REJECTED", "LICENSE", 0);

    flyway.migrate();

    assertThat(jdbc.queryForMap("select status, reason, attempts from photo_candidates where file_title = 'host.jpg'"))
        .containsEntry("status", "PENDING").containsEntry("reason", null).containsEntry("attempts", 0);
    assertThat(jdbc.queryForMap("select status, reason from photo_candidates where file_title = 'licence.jpg'"))
        .containsEntry("status", "REJECTED").containsEntry("reason", "LICENSE");
  }

  private void insert(String file, String status, String reason, int attempts) {
    jdbc.update(
        "insert into photo_candidates (id, place_id, source, file_title, status, reason, attempts, next_attempt_at)"
            + " values (?, ?, 'WIKIDATA_P18', ?, ?, ?, ?, now() - interval '1 day')",
        UUID.randomUUID(), PLACE.value(), file, status, reason, attempts);
  }
}
