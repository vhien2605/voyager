package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.place_service.application.usecase.GoogleLinkUseCase;
import vt.voyager.place_service.domain.port.TransactionRunner;
import vt.voyager.place_service.domain.repository.GoogleLinkRepository;

/** TC-011 phần integration và TC-013 phần Google (place-coverage). */
class GoogleLinkIntegrationTest extends CoverageTestSupport {
  @Autowired GoogleLinkRepository links;
  @Autowired TransactionRunner tx;
  @Autowired Flyway flyway;

  String status(String placeId) {
    return jdbc.query(
        "select status from google_place_links where place_id = ?::uuid",
        rs -> rs.next() ? rs.getString(1) : null,
        placeId);
  }

  @Test
  void v11QueuesPlacesWithAnOsmRefAndNoGoogleRef() {
    flyway.clean();
    Flyway.configure().configuration(flyway.getConfiguration()).target("10").load().migrate();
    jdbc.update(
        "insert into place_provider_refs (place_id, provider, external_id) values (?::uuid, 'GOOGLE', 'ChIJ-seed')",
        seed("0002"));

    flyway.migrate();

    assertThat(status(seed("0001"))).isEqualTo("PENDING");
    assertThat(status(seed("0002"))).isNull();
  }

  @Test
  void ingestQueuesCreatedAndMergedPlaces_andTheJobLinksThem() {
    jdbc.update("delete from google_place_links");
    jdbc.update(
        "insert into place_provider_refs (place_id, provider, external_id) values (?::uuid, 'GOOGLE', 'ChIJ-taken')",
        seed("0106"));

    ingestDaNang();

    String peak = placeIdOf("node/9000000101");
    assertThat(status(peak)).isEqualTo("PENDING");
    assertThat(status(seed("0106"))).isNull();
    assertThat(status(seed("0101"))).satisfiesAnyOf(s -> assertThat(s).isEqualTo("PENDING"), s -> assertThat(s).isNull());

    jdbc.update("update google_place_links set status = 'NO_MATCH' where place_id <> ?::uuid", peak);
    var useCase =
        new GoogleLinkUseCase(
            links,
            (text, area, size) -> List.of(text.equals("[TEST] Đỉnh Z") ? "ChIJ-peak" : "ChIJ-taken"),
            tx,
            Clock.fixed(Instant.now().plusSeconds(60), ZoneOffset.UTC),
            true,
            d -> {});
    assertThat(useCase.runOnce()).isTrue();

    assertThat(status(peak)).isEqualTo("LINKED");
    assertThat(
            jdbc.queryForObject(
                "select external_id from place_provider_refs where place_id = ?::uuid and provider = 'GOOGLE'",
                String.class,
                peak))
        .isEqualTo("ChIJ-peak");
    assertThat(jdbc.queryForObject("select google_place_id from google_place_links where place_id = ?::uuid", String.class, peak))
        .isEqualTo("ChIJ-peak");
    assertThat(ingest.photoCoverage().googleLinks().get(vt.voyager.place_service.domain.value.GoogleLinkStatus.LINKED))
        .isEqualTo(1L);
  }

  @Test
  void anIdThatBelongsToAnotherPlaceIsAConflict() {
    jdbc.update("delete from google_place_links");
    jdbc.update(
        "insert into place_provider_refs (place_id, provider, external_id) values (?::uuid, 'GOOGLE', 'ChIJ-taken')",
        seed("0002"));
    links.enqueue(new vt.voyager.place_service.domain.value.PlaceId(java.util.UUID.fromString(seed("0001"))), Instant.now());
    var useCase =
        new GoogleLinkUseCase(links, (t, a, s) -> List.of("ChIJ-taken"), tx, Clock.fixed(Instant.now().plusSeconds(60), ZoneOffset.UTC), true, d -> {});

    useCase.runOnce();

    assertThat(status(seed("0001"))).isEqualTo("CONFLICT");
    assertThat(jdbc.queryForObject("select count(*) from place_provider_refs where external_id = 'ChIJ-taken'", Integer.class))
        .isEqualTo(1);
  }
}
