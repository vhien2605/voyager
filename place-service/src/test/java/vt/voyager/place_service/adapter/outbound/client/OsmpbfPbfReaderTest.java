package vt.voyager.place_service.adapter.outbound.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vt.voyager.place_service.domain.exception.IngestFailedException;
import vt.voyager.place_service.domain.port.PbfVisitor;
import vt.voyager.place_service.ingest.fixture.DanangMiniFixture;
import vt.voyager.place_service.ingest.fixture.PbfWriter;

/** Adapter osmpbf đọc đúng node dense, node thường, way, relation; phát hiện file hỏng (TC-008). */
class OsmpbfPbfReaderTest {
  @TempDir Path dir;

  @Test
  void readsEveryElementKindWithTags() throws IOException {
    Path file =
        new PbfWriter()
            .node(1, 16.0612345, 108.2265432, "amenity", "cafe", "name", "Dense")
            .node(2, 16.1, 108.3)
            .plainNode(3, 15.5, 107.5, "tourism", "museum")
            .way(10, new long[] {1, 2, 3}, "highway", "residential")
            .relation(20, List.of(new PbfWriter.Member("way", 10, "outer"), new PbfWriter.Member("node", 3, "")), "type", "multipolygon")
            .write(dir.resolve("all.osm.pbf"));
    var nodes = new java.util.TreeMap<Long, String>();
    var nodeTags = new java.util.HashMap<Long, Map<String, String>>();
    var ways = new ArrayList<String>();
    var relations = new ArrayList<String>();
    new OsmpbfPbfReader()
        .read(
            file,
            new PbfVisitor() {
              @Override
              public void node(long id, double lat, double lon, Map<String, String> tags) {
                nodes.put(id, Math.round(lat * 1e7) + "," + Math.round(lon * 1e7));
                nodeTags.put(id, tags);
              }

              @Override
              public void way(long id, long[] refs, Map<String, String> tags) {
                ways.add(id + java.util.Arrays.toString(refs) + tags);
              }

              @Override
              public void relation(long id, List<Member> members, Map<String, String> tags) {
                relations.add(id + members.toString() + tags);
              }
            });
    assertThat(nodes)
        .containsEntry(1L, "160612345,1082265432")
        .containsEntry(2L, "161000000,1083000000")
        .containsEntry(3L, "155000000,1075000000")
        .hasSize(3);
    assertThat(nodeTags.get(1L)).isEqualTo(Map.of("amenity", "cafe", "name", "Dense"));
    assertThat(nodeTags.get(2L)).isEmpty();
    assertThat(nodeTags.get(3L)).isEqualTo(Map.of("tourism", "museum"));
    assertThat(ways).containsExactly("10[1, 2, 3]{highway=residential}");
    assertThat(relations)
        .containsExactly(
            "20[Member[type=way, ref=10, role=outer], Member[type=node, ref=3, role=]]{type=multipolygon}");
  }

  @Test
  void skipsElementKindsTheVisitorDoesNotWant() throws IOException {
    Path file = DanangMiniFixture.write(dir.resolve("mini.osm.pbf"));
    var seen = new ArrayList<String>();
    new OsmpbfPbfReader()
        .read(
            file,
            new PbfVisitor() {
              @Override
              public boolean wantsNodes() {
                return false;
              }

              @Override
              public boolean wantsWays() {
                return false;
              }

              @Override
              public void relation(long id, List<Member> members, Map<String, String> tags) {
                seen.add("r" + id);
              }

              @Override
              public void node(long id, double lat, double lon, Map<String, String> tags) {
                seen.add("n" + id);
              }
            });
    assertThat(seen).containsExactlyInAnyOrder("r1891418", "r19337535", "r7000000001");
  }

  @Test
  void truncatedOrCorruptFilesAreUnreadable() throws IOException {
    byte[] bytes = Files.readAllBytes(DanangMiniFixture.write(dir.resolve("mini.osm.pbf")));
    Path truncated = Files.write(dir.resolve("truncated.osm.pbf"), java.util.Arrays.copyOf(bytes, bytes.length - 10));
    assertThatThrownBy(() -> new OsmpbfPbfReader().read(truncated, new PbfVisitor() {}))
        .isInstanceOf(IngestFailedException.class)
        .extracting(e -> ((IngestFailedException) e).code())
        .isEqualTo("PBF_UNREADABLE");
    byte[] corrupt = bytes.clone();
    for (int i = 40; i < corrupt.length; i += 7) {
      corrupt[i] = (byte) ~corrupt[i];
    }
    Path garbage = Files.write(dir.resolve("corrupt.osm.pbf"), corrupt);
    assertThatThrownBy(() -> new OsmpbfPbfReader().read(garbage, new PbfVisitor() {}))
        .isInstanceOf(IngestFailedException.class);
    assertThatThrownBy(() -> new OsmpbfPbfReader().read(dir.resolve("missing.pbf"), new PbfVisitor() {}))
        .isInstanceOf(IngestFailedException.class);
  }
}
