package vt.voyager.place_service.ingest.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Ghi fixture ra {@code target/ingest-fixture/danang-mini.osm.pbf} cho e2e (C-21): {@code
 * stack.mjs} chạy test này trước khi bật place-service với {@code VOYAGER_INGEST_SOURCE_FILE}. Từ
 * place-coverage, file chứa {@link CoverageFixture} (toàn bộ fixture Đà Nẵng cộng phần tử của bốn
 * nhóm thẻ mới), để e2e của cả hai lát dùng chung một lần nạp.
 */
class DanangMiniFixtureWriterTest {
  public static final Path OUTPUT = Path.of("target", "ingest-fixture", "danang-mini.osm.pbf");

  @Test
  void writesTheFixtureForEndToEndTests() throws IOException {
    Path file = CoverageFixture.write(OUTPUT);
    assertThat(Files.size(file)).isGreaterThan(500);
  }
}
