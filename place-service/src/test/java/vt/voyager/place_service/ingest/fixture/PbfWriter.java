package vt.voyager.place_service.ingest.fixture;

import com.google.protobuf.ByteString;
import crosby.binary.Osmformat;
import crosby.binary.file.BlockOutputStream;
import crosby.binary.file.FileBlock;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ghi file PBF nhỏ cho test bằng các class protobuf đi kèm osmpbf. Node có thể ghi dạng dense
 * (như file Geofabrik) hoặc dạng thường, để đọc thử cả hai nhánh của adapter.
 */
public final class PbfWriter {
  public record Node(long id, double lat, double lon, Map<String, String> tags, boolean dense) {}

  public record Way(long id, long[] refs, Map<String, String> tags) {}

  public record Member(String type, long ref, String role) {}

  public record Relation(long id, List<Member> members, Map<String, String> tags) {}

  private final List<Node> nodes = new ArrayList<>();
  private final List<Way> ways = new ArrayList<>();
  private final List<Relation> relations = new ArrayList<>();

  public PbfWriter node(long id, double lat, double lon, String... tags) {
    nodes.add(new Node(id, lat, lon, tags(tags), true));
    return this;
  }

  public PbfWriter plainNode(long id, double lat, double lon, String... tags) {
    nodes.add(new Node(id, lat, lon, tags(tags), false));
    return this;
  }

  public PbfWriter way(long id, long[] refs, String... tags) {
    ways.add(new Way(id, refs, tags(tags)));
    return this;
  }

  public PbfWriter relation(long id, List<Member> members, String... tags) {
    relations.add(new Relation(id, members, tags(tags)));
    return this;
  }

  public static Map<String, String> tags(String... pairs) {
    var map = new LinkedHashMap<String, String>();
    for (int i = 0; i < pairs.length; i += 2) {
      map.put(pairs[i], pairs[i + 1]);
    }
    return map;
  }

  public Path write(Path file) throws IOException {
    Files.createDirectories(file.toAbsolutePath().getParent());
    try (OutputStream raw = Files.newOutputStream(file);
        var out = new BlockOutputStream(raw)) {
      var header =
          Osmformat.HeaderBlock.newBuilder()
              .addRequiredFeatures("OsmSchema-V0.6")
              .addRequiredFeatures("DenseNodes")
              .setWritingprogram("voyager-test")
              .build();
      out.write(FileBlock.newInstance("OSMHeader", header.toByteString(), null));
      var dense = nodes.stream().filter(Node::dense).toList();
      var plain = nodes.stream().filter(n -> !n.dense()).toList();
      if (!dense.isEmpty()) {
        var b = new Block();
        var d = Osmformat.DenseNodes.newBuilder();
        long id = 0, lat = 0, lon = 0;
        boolean anyTags = dense.stream().anyMatch(n -> !n.tags().isEmpty());
        for (Node n : dense) {
          d.addId(n.id() - id);
          d.addLat(units(n.lat()) - lat);
          d.addLon(units(n.lon()) - lon);
          id = n.id();
          lat = units(n.lat());
          lon = units(n.lon());
          if (anyTags) {
            n.tags().forEach((k, v) -> d.addKeysVals(b.str(k)).addKeysVals(b.str(v)));
            d.addKeysVals(0);
          }
        }
        out.write(b.block(Osmformat.PrimitiveGroup.newBuilder().setDense(d)));
      }
      if (!plain.isEmpty()) {
        var b = new Block();
        var g = Osmformat.PrimitiveGroup.newBuilder();
        for (Node n : plain) {
          var nb = Osmformat.Node.newBuilder().setId(n.id()).setLat(units(n.lat())).setLon(units(n.lon()));
          n.tags().forEach((k, v) -> nb.addKeys(b.str(k)).addVals(b.str(v)));
          g.addNodes(nb);
        }
        out.write(b.block(g));
      }
      if (!ways.isEmpty()) {
        var b = new Block();
        var g = Osmformat.PrimitiveGroup.newBuilder();
        for (Way w : ways) {
          var wb = Osmformat.Way.newBuilder().setId(w.id());
          w.tags().forEach((k, v) -> wb.addKeys(b.str(k)).addVals(b.str(v)));
          long prev = 0;
          for (long ref : w.refs()) {
            wb.addRefs(ref - prev);
            prev = ref;
          }
          g.addWays(wb);
        }
        out.write(b.block(g));
      }
      if (!relations.isEmpty()) {
        var b = new Block();
        var g = Osmformat.PrimitiveGroup.newBuilder();
        for (Relation r : relations) {
          var rb = Osmformat.Relation.newBuilder().setId(r.id());
          r.tags().forEach((k, v) -> rb.addKeys(b.str(k)).addVals(b.str(v)));
          long prev = 0;
          for (Member m : r.members()) {
            rb.addMemids(m.ref() - prev);
            prev = m.ref();
            rb.addRolesSid(b.str(m.role()));
            rb.addTypes(
                switch (m.type()) {
                  case "node" -> Osmformat.Relation.MemberType.NODE;
                  case "way" -> Osmformat.Relation.MemberType.WAY;
                  default -> Osmformat.Relation.MemberType.RELATION;
                });
          }
          g.addRelations(rb);
        }
        out.write(b.block(g));
      }
    }
    return file;
  }

  /** Độ chi tiết mặc định 100 nano độ: giá trị lưu là toạ độ × 10^7. */
  private static long units(double degrees) {
    return Math.round(degrees * 1e7);
  }

  private static final class Block {
    private final Map<String, Integer> index = new LinkedHashMap<>();

    Block() {
      index.put("", 0);
    }

    int str(String s) {
      return index.computeIfAbsent(s, k -> index.size());
    }

    FileBlock block(Osmformat.PrimitiveGroup.Builder group) {
      var table = Osmformat.StringTable.newBuilder();
      index.keySet().forEach(s -> table.addS(ByteString.copyFromUtf8(s)));
      var block =
          Osmformat.PrimitiveBlock.newBuilder().setStringtable(table).addPrimitivegroup(group).build();
      return FileBlock.newInstance("OSMData", block.toByteString(), null);
    }
  }
}
