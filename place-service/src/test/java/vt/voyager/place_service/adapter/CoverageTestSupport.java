package vt.voyager.place_service.adapter;

import java.io.IOException;
import java.nio.file.Path;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import vt.voyager.place_service.ingest.fixture.CoverageFixture;

/** Như {@link IngestTestSupport} nhưng nạp {@link CoverageFixture} (place-coverage). */
public abstract class CoverageTestSupport extends AbstractIngestTestSupport {
  public static final Path COVERAGE_FIXTURE = Path.of("target", "ingest-it", "coverage.osm.pbf");

  @DynamicPropertySource
  static void coverageFixture(DynamicPropertyRegistry registry) throws IOException {
    CoverageFixture.write(COVERAGE_FIXTURE);
    registry.add("voyager.ingest.source-file", () -> COVERAGE_FIXTURE.toAbsolutePath().toString());
  }

  protected String placeIdOf(String osmRef) {
    return jdbc.queryForObject(
        "select place_id::text from place_provider_refs where provider = 'OSM' and external_id = ?",
        String.class,
        osmRef);
  }
}
