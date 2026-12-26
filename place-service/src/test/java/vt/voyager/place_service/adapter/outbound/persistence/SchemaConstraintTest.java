package vt.voyager.place_service.adapter.outbound.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.place_service.adapter.ApiTestSupport;

/** TC-015, TC-016: ràng buộc DB chặn seed sai; schema không chứa dữ liệu bị cấm. */
class SchemaConstraintTest extends ApiTestSupport {

  static final String PLACE =
      "insert into places(id, name, description, area, address, data_updated_on)"
          + " values ('%s', 'Thử', 'Thử', 'DA_NANG', 'Thử', date '2026-12-25');";

  /** Một ảnh hợp lệ của Place '%s'; các ca dưới đây sửa đúng một cột cho sai. */
  static final String PHOTO =
      "insert into place_photos(id, place_id, position, source, source_page_url, thumb_source_url,"
          + " display_source_url, author, license, license_url, status, thumb_key, display_key)"
          + " values (gen_random_uuid(), '%s', 0, 'WIKIMEDIA_COMMONS', 'https://commons.wikimedia.org/wiki/File:X.jpg',"
          + " 'https://upload.wikimedia.org/t.jpg', 'https://upload.wikimedia.org/d.jpg', 'Nguyễn A',"
          + " 'CC-BY-SA-4.0', 'https://creativecommons.org/licenses/by-sa/4.0/', 'PENDING', null, null)";

  @Autowired TransactionTemplate tx;

  @ParameterizedTest
  @ValueSource(
      strings = {
        "'CC-BY-SA-4.0'→'CC-BY-NC-4.0'",
        "'CC-BY-SA-4.0'→'CC-BY-ND-4.0'",
        "'Nguyễn A'→''",
        "'https://creativecommons.org/licenses/by-sa/4.0/'→''",
        "'https://commons.wikimedia.org/wiki/File:X.jpg'→''",
        "'WIKIMEDIA_COMMONS'→'GOOGLE'",
        "'PENDING', null, null→'STORED', 'places/a-thumb', null",
        "'PENDING', null, null→'DONE', null, null"
      })
  void rejectsInvalidSeedPhotos(String change) {
    String[] parts = change.split("→");
    assertThat(PHOTO).contains(parts[0]);
    String id = UUID.randomUUID().toString();
    String sql = PLACE.formatted(id) + PHOTO.replace(parts[0], parts[1]).formatted(id);
    Integer before = jdbc.queryForObject("select count(*) from place_photos", Integer.class);

    assertThatThrownBy(() -> tx.executeWithoutResult(status -> jdbc.execute(sql)))
        .as(change)
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("constraint");
    assertThat(jdbc.queryForObject("select count(*) from place_photos", Integer.class)).isEqualTo(before);
  }

  @Test
  void aValidPhotoIsAccepted() {
    String id = UUID.randomUUID().toString();
    tx.executeWithoutResult(
        status -> {
          jdbc.execute(PLACE.formatted(id) + PHOTO.formatted(id));
          status.setRollbackOnly();
        });
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "insert into places(id, name, description, area, address, data_updated_on)"
            + " values ('%s', 'Thử', 'Thử', 'HUE', 'Thử', date '2026-12-25')",
        PLACE + "insert into place_category_links(place_id, category) values ('%s', 'SPA')",
        PLACE + "insert into place_provider_refs(place_id, provider, external_id) values ('%s', 'TRIPADVISOR', 'x')",
        PLACE + "insert into place_provider_refs(place_id, provider, external_id) values ('%s', 'GOOGLE', 'a'), ('%s', 'GOOGLE', 'b')",
        PLACE + "insert into opening_periods(place_id, day_of_week, opens, closes, all_day) values ('%s', 1, '08:00', null, true)",
        PLACE + "insert into opening_periods(place_id, day_of_week, opens, closes, all_day) values ('%s', 1, null, null, false)",
        PLACE + "insert into opening_periods(place_id, day_of_week, opens, closes, all_day) values ('%s', 1, '08:00', '08:00', false)",
        PLACE + "insert into opening_periods(place_id, day_of_week, opens, closes, all_day) values ('%s', 8, '08:00', '09:00', false)",
        "insert into places(id, name, description, area, address, latitude, longitude, data_updated_on)"
            + " values ('%s', 'Thử', 'Thử', 'DA_NANG', 'Thử', 16.0, 108.2, date '2026-12-25')",
        "insert into places(id, name, description, area, address, latitude, data_updated_on, coordinates_source)"
            + " values ('%s', 'Thử', 'Thử', 'DA_NANG', 'Thử', 16.0, date '2026-12-25', 'OSM')",
        "insert into places(id, name, description, area, address, latitude, longitude, coordinates_source, data_updated_on)"
            + " values ('%s', 'Thử', 'Thử', 'DA_NANG', 'Thử', 16.0, 108.2, 'GOOGLE', date '2026-12-25')",
        "insert into places(id, name, description, area, address, ticket_price_min_vnd, ticket_price_max_vnd, data_updated_on)"
            + " values ('%s', 'Thử', 'Thử', 'DA_NANG', 'Thử', 200, 100, date '2026-12-25')",
        "insert into places(id, name, description, area, address, ticket_price_min_vnd, ticket_price_max_vnd, data_updated_on)"
            + " values ('%s', 'Thử', 'Thử', 'DA_NANG', 'Thử', -1, 100, date '2026-12-25')",
        "insert into places(id, name, description, area, address, suggested_duration_minutes, data_updated_on)"
            + " values ('%s', 'Thử', 'Thử', 'DA_NANG', 'Thử', 0, date '2026-12-25')",
        "insert into places(id, name, description, area, address, data_updated_on)"
            + " values ('%s', '', 'Thử', 'DA_NANG', 'Thử', date '2026-12-25')"
      })
  void rejectsInvalidSeedRows(String statement) {
    String id = UUID.randomUUID().toString();
    String sql = statement.replace("%s", id);
    Integer before = jdbc.queryForObject("select count(*) from places", Integer.class);

    assertThatThrownBy(() -> tx.executeWithoutResult(status -> jdbc.execute(sql)))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("constraint");
    assertThat(jdbc.queryForObject("select count(*) from places", Integer.class)).isEqualTo(before);
  }

  @Test
  void oneGoogleIdCannotBelongToTwoPlaces() {
    String a = UUID.randomUUID().toString();
    String b = UUID.randomUUID().toString();
    String sql =
        PLACE.formatted(a)
            + PLACE.formatted(b)
            + "insert into place_provider_refs(place_id, provider, external_id) values"
            + " ('%s', 'GOOGLE', 'same'), ('%s', 'GOOGLE', 'same')".formatted(a, b);

    assertThatThrownBy(() -> tx.executeWithoutResult(status -> jdbc.execute(sql)))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("place_provider_refs_provider_external_id_key");
  }

  @Test
  void schemaHoldsNoIdentitySearchOrGoogleContent() {
    List<String> columns =
        jdbc.queryForList(
            "select table_name || '.' || column_name from information_schema.columns"
                + " where table_schema = 'public' and table_name <> 'flyway_schema_history'",
            String.class);
    Pattern forbidden = Pattern.compile("user|account|session|query|search|keyword|(^|[._])ip($|_)");

    assertThat(columns).isNotEmpty().noneMatch(c -> forbidden.matcher(c).find());
    // Chỉ hàng đợi Google Link (ADR-022) được mang chữ google, và nó chỉ giữ Place ID của Google
    // (loại dữ liệu duy nhất Google cho lưu lâu), không tên, địa chỉ hay ảnh.
    assertThat(columns)
        .filteredOn(c -> c.contains("google"))
        .containsExactlyInAnyOrder(
            "google_place_links.place_id",
            "google_place_links.status",
            "google_place_links.attempts",
            "google_place_links.next_attempt_at",
            "google_place_links.google_place_id",
            "google_place_links.last_error",
            "google_place_links.updated_at");
    // Bộ đếm quota không mang gì ngoài tháng và số lời gọi (RULE-08).
    assertThat(columns)
        .filteredOn(c -> c.startsWith("provider_photo_quota."))
        .containsExactlyInAnyOrder("provider_photo_quota.month", "provider_photo_quota.calls");
  }
}
