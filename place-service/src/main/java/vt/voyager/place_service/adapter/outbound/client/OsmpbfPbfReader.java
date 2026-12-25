package vt.voyager.place_service.adapter.outbound.client;

import crosby.binary.BinaryParser;
import crosby.binary.Osmformat;
import crosby.binary.file.BlockInputStream;
import crosby.binary.file.FileBlock;
import java.io.BufferedInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import vt.voyager.place_service.domain.exception.IngestFailedException;
import vt.voyager.place_service.domain.port.PbfReader;
import vt.voyager.place_service.domain.port.PbfVisitor;

/**
 * {@link PbfReader} bằng thư viện osmpbf (LGPL-3.0, dùng dạng thư viện, ADR-011). Đọc luồng, không
 * nạp cả file vào bộ nhớ. osmpbf coi file bị cắt giữa một block là đã đọc xong, nên adapter so vị
 * trí cuối block cuối cùng với kích thước file để phát hiện file hỏng.
 */
@Component
public class OsmpbfPbfReader implements PbfReader {

  @Override
  public void read(Path file, PbfVisitor visitor) {
    long size;
    try {
      size = Files.size(file);
    } catch (IOException e) {
      throw unreadable("Không đọc được file " + file.getFileName(), e);
    }
    try (var counting = new CountingInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
      var parser = new Parser(visitor, counting);
      new BlockInputStream(counting, parser).process();
      if (parser.lastBlockEnd != size) {
        throw unreadable("File PBF bị cắt ngắn tại byte " + parser.lastBlockEnd, null);
      }
    } catch (IOException | UncheckedIOException e) {
      // Dữ liệu nén hỏng: osmpbf bọc lỗi giải nén trong UncheckedIOException.
      throw unreadable("File PBF hỏng: " + e.getMessage(), e);
    }
  }

  private static IngestFailedException unreadable(String message, Throwable cause) {
    return new IngestFailedException("PBF_UNREADABLE", message, cause);
  }

  /** Đếm số byte đã đọc. */
  static final class CountingInputStream extends FilterInputStream {
    long count;

    CountingInputStream(InputStream in) {
      super(in);
    }

    @Override
    public int read() throws IOException {
      int b = super.read();
      if (b >= 0) {
        count++;
      }
      return b;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
      int n = super.read(buffer, offset, length);
      if (n > 0) {
        count += n;
      }
      return n;
    }

    @Override
    public long skip(long n) throws IOException {
      long skipped = super.skip(n);
      count += skipped;
      return skipped;
    }
  }

  private static final class Parser extends BinaryParser {
    private final PbfVisitor visitor;
    private final CountingInputStream input;
    long lastBlockEnd;

    Parser(PbfVisitor visitor, CountingInputStream input) {
      this.visitor = visitor;
      this.input = input;
    }

    @Override
    public void handleBlock(FileBlock block) {
      try {
        super.handleBlock(block);
      } catch (Error e) {
        // osmpbf ném Error("ParseError") khi protobuf của block hỏng.
        if (e.getClass() != Error.class) {
          throw e;
        }
        throw unreadable("Block PBF hỏng", e);
      }
      lastBlockEnd = input.count;
    }

    @Override
    public void complete() {}

    @Override
    protected void parse(Osmformat.HeaderBlock header) {}

    @Override
    protected void parseNodes(List<Osmformat.Node> nodes) {
      if (!visitor.wantsNodes()) {
        return;
      }
      for (Osmformat.Node node : nodes) {
        visitor.node(
            node.getId(),
            parseLat(node.getLat()),
            parseLon(node.getLon()),
            tags(node.getKeysList(), node.getValsList()));
      }
    }

    @Override
    protected void parseDense(Osmformat.DenseNodes dense) {
      if (!visitor.wantsNodes()) {
        return;
      }
      long id = 0;
      long lat = 0;
      long lon = 0;
      int kv = 0;
      int keysVals = dense.getKeysValsCount();
      for (int i = 0; i < dense.getIdCount(); i++) {
        id += dense.getId(i);
        lat += dense.getLat(i);
        lon += dense.getLon(i);
        Map<String, String> tags = Map.of();
        if (kv < keysVals) {
          var map = new HashMap<String, String>();
          while (kv < keysVals && dense.getKeysVals(kv) != 0) {
            map.put(
                getStringById(dense.getKeysVals(kv)), getStringById(dense.getKeysVals(kv + 1)));
            kv += 2;
          }
          kv++; // bỏ số 0 phân cách
          tags = map;
        }
        visitor.node(id, parseLat(lat), parseLon(lon), tags);
      }
    }

    @Override
    protected void parseWays(List<Osmformat.Way> ways) {
      if (!visitor.wantsWays()) {
        return;
      }
      for (Osmformat.Way way : ways) {
        long[] refs = new long[way.getRefsCount()];
        long ref = 0;
        for (int i = 0; i < refs.length; i++) {
          ref += way.getRefs(i);
          refs[i] = ref;
        }
        visitor.way(way.getId(), refs, tags(way.getKeysList(), way.getValsList()));
      }
    }

    @Override
    protected void parseRelations(List<Osmformat.Relation> relations) {
      if (!visitor.wantsRelations()) {
        return;
      }
      for (Osmformat.Relation relation : relations) {
        var members = new ArrayList<PbfVisitor.Member>(relation.getMemidsCount());
        long memberId = 0;
        for (int i = 0; i < relation.getMemidsCount(); i++) {
          memberId += relation.getMemids(i);
          String type =
              switch (relation.getTypes(i)) {
                case NODE -> "node";
                case WAY -> "way";
                case RELATION -> "relation";
              };
          members.add(
              new PbfVisitor.Member(type, memberId, getStringById(relation.getRolesSid(i))));
        }
        visitor.relation(
            relation.getId(), members, tags(relation.getKeysList(), relation.getValsList()));
      }
    }

    private Map<String, String> tags(List<Integer> keys, List<Integer> values) {
      if (keys.isEmpty()) {
        return Map.of();
      }
      var map = new HashMap<String, String>(keys.size() * 2);
      for (int i = 0; i < keys.size(); i++) {
        map.put(getStringById(keys.get(i)), getStringById(values.get(i)));
      }
      return map;
    }
  }
}
