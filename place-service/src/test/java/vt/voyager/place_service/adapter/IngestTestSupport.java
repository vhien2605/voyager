package vt.voyager.place_service.adapter;

import java.io.IOException;
import java.nio.file.Path;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import vt.voyager.place_service.ingest.fixture.DanangMiniFixture;

/**
 * Nạp fixture {@link DanangMiniFixture} qua HTTP và worker thật (TC-007, TC-011…TC-015 của
 * place-ingest).
 */
public abstract class IngestTestSupport extends AbstractIngestTestSupport {
  public static final Path FIXTURE = Path.of("target", "ingest-it", "danang-mini.osm.pbf");

  @DynamicPropertySource
  static void fixture(DynamicPropertyRegistry registry) throws IOException {
    DanangMiniFixture.write(FIXTURE);
    registry.add("voyager.ingest.source-file", () -> FIXTURE.toAbsolutePath().toString());
  }
}
