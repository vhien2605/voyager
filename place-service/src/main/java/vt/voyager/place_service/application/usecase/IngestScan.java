package vt.voyager.place_service.application.usecase;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import vt.voyager.place_service.domain.exception.IngestFailedException;
import vt.voyager.place_service.domain.port.PbfReader;
import vt.voyager.place_service.domain.port.PbfVisitor;
import vt.voyager.place_service.domain.value.BoundaryPolygon;
import vt.voyager.place_service.domain.value.CategoryMapping;
import vt.voyager.place_service.domain.value.Coordinates;
import vt.voyager.place_service.domain.value.IngestCandidate;
import vt.voyager.place_service.domain.value.IngestTarget;
import vt.voyager.place_service.domain.value.OpeningHoursParser;
import vt.voyager.place_service.domain.value.OsmRef;
import vt.voyager.place_service.domain.value.SkipReason;

/**
 * Bước SCAN (ADR-011): ba lượt đọc luồng.
 *
 * <ol>
 *   <li>Relation: way thành viên của ranh giới Province và các Destination; relation POI được ghi
 *       nhận để đếm {@code UNSUPPORTED_GEOMETRY} nếu nằm trong Province.
 *   <li>Way: node ref của way ranh giới và của way POI.
 *   <li>Node: toạ độ của các node cần; node POI được chuẩn hoá và giữ lại tới khi có ranh giới.
 * </ol>
 *
 * Sau lượt 3: ghép ranh giới, kiểm từng POI trong Province và gán Destination. Node ref được giữ
 * trong mảng {@code long[]} đã sắp xếp để bộ nhớ có giới hạn.
 */
public final class IngestScan {
  /** Gọi {@code tick} sau mỗi chừng này phần tử, để worker ghi heartbeat. */
  static final int TICK_EVERY = 10_000;

  private static final Coordinates PLACEHOLDER = new Coordinates(0, 0);

  /** Số đếm của bước SCAN. */
  public record Counts(long read, Map<SkipReason, Long> skipped, long openingHoursUnparsed) {}

  private final IngestTarget target;
  private final Runnable tick;
  private final Map<SkipReason, Long> skipped = new EnumMap<>(SkipReason.class);
  private long read;
  private long elements;

  // Lượt 1
  private final Set<Long> provinceWays = new HashSet<>();
  private final Map<Long, Set<Long>> destinationWays = new HashMap<>();
  private final Map<Long, Long> relationProbeWay = new HashMap<>();
  private final Map<Long, Long> relationProbeNode = new HashMap<>();
  private final Set<Long> boundaryWayIds = new HashSet<>();
  // Lượt 2
  private final Map<Long, long[]> boundaryWayRefs = new HashMap<>();
  private final List<WayPoi> wayPois = new ArrayList<>();
  private final LongList neededNodes = new LongList();
  // Lượt 3
  private long[] nodeIds;
  private double[] nodeLat;
  private double[] nodeLon;
  private final List<IngestCandidate> nodePois = new ArrayList<>();

  private record WayPoi(long id, long[] refs, Map<String, String> tags) {}

  private IngestScan(IngestTarget target, Runnable tick) {
    this.target = target;
    this.tick = tick;
  }

  /**
   * Quét {@code file} cho {@code target}; mỗi candidate trong Province được đưa vào {@code sink}.
   * Ranh giới Province không ghép được thì ném {@code IngestFailedException}
   * ({@code BOUNDARY_INCOMPLETE}) trước khi đưa candidate nào ra.
   */
  public static Counts run(
      PbfReader reader,
      Path file,
      IngestTarget target,
      Consumer<IngestCandidate> sink,
      Runnable tick) {
    return new IngestScan(target, tick).scan(reader, file, sink);
  }

  private Counts scan(PbfReader reader, Path file, Consumer<IngestCandidate> sink) {
    reader.read(file, new RelationPass());
    reader.read(file, new WayPass());
    long[] ids = neededNodes.sortedDistinct();
    nodeIds = ids;
    nodeLat = new double[ids.length];
    nodeLon = new double[ids.length];
    Arrays.fill(nodeLat, Double.NaN);
    reader.read(file, new NodePass());

    if (provinceWays.isEmpty()) {
      throw new IngestFailedException(
          "BOUNDARY_INCOMPLETE", "Không có relation ranh giới " + target.relationId());
    }
    BoundaryPolygon province = polygon(provinceWays);
    Map<String, List<BoundaryPolygon>> destinations = new LinkedHashMap<>();
    for (var entry : target.destinations().entrySet()) {
      var polygons = new ArrayList<BoundaryPolygon>();
      for (long relation : entry.getValue()) {
        Set<Long> ways = destinationWays.get(relation);
        if (ways != null) {
          polygons.add(polygon(ways));
        }
      }
      destinations.put(entry.getKey(), polygons);
    }

    long unparsed = 0;
    var accepted = new ArrayList<IngestCandidate>(nodePois);
    for (WayPoi way : wayPois) {
      var points = new ArrayList<Coordinates>();
      for (long ref : way.refs()) {
        Coordinates c = coordinates(ref);
        if (c != null) {
          points.add(c);
        }
      }
      var result =
          IngestCandidate.normalize(
              new OsmRef(OsmRef.Type.WAY, way.id()), way.tags(), IngestCandidate.average(points));
      switch (result) {
        case IngestCandidate.Accepted a -> accepted.add(a.candidate());
        case IngestCandidate.Skipped s -> skip(s.reason());
      }
    }
    for (Long probe : relationProbeNode.values()) {
      Coordinates c = coordinates(probe);
      if (c != null && province.contains(c.latitude(), c.longitude())) {
        skip(SkipReason.UNSUPPORTED_GEOMETRY);
      }
    }
    for (IngestCandidate candidate : accepted) {
      Coordinates at = candidate.coordinates();
      if (!province.contains(at.latitude(), at.longitude())) {
        skip(SkipReason.OUT_OF_PROVINCE);
        continue;
      }
      String destination = null;
      for (var entry : destinations.entrySet()) {
        if (entry.getValue().stream().anyMatch(p -> p.contains(at.latitude(), at.longitude()))) {
          destination = entry.getKey();
          break;
        }
      }
      if (candidate.openingHoursRaw() != null
          && OpeningHoursParser.parse(candidate.openingHoursRaw()).isEmpty()) {
        unparsed++;
      }
      sink.accept(candidate.withDestination(destination));
    }
    return new Counts(read, Map.copyOf(skipped), unparsed);
  }

  private BoundaryPolygon polygon(Set<Long> wayIds) {
    var ways = new ArrayList<long[]>();
    for (long id : wayIds) {
      long[] refs = boundaryWayRefs.get(id);
      if (refs == null) {
        throw new IngestFailedException("BOUNDARY_INCOMPLETE", "Thiếu way ranh giới " + id);
      }
      ways.add(refs);
    }
    return BoundaryPolygon.assemble(ways, this::coordinates);
  }

  private Coordinates coordinates(long nodeId) {
    int i = Arrays.binarySearch(nodeIds, nodeId);
    if (i < 0 || Double.isNaN(nodeLat[i])) {
      return null;
    }
    return new Coordinates(nodeLat[i], nodeLon[i]);
  }

  private void skip(SkipReason reason) {
    skipped.merge(reason, 1L, Long::sum);
  }

  private void count() {
    if (++elements % TICK_EVERY == 0) {
      tick.run();
    }
  }

  /** Chuẩn hoá với toạ độ tạm để biết sớm POI có bị bỏ vì tên hay danh mục không. */
  private IngestCandidate.Skipped precheck(OsmRef ref, Map<String, String> tags) {
    return IngestCandidate.normalize(ref, tags, PLACEHOLDER) instanceof IngestCandidate.Skipped s
        ? s
        : null;
  }

  private final class RelationPass implements PbfVisitor {
    private final Set<Long> destinationRelations = new HashSet<>();

    RelationPass() {
      target.destinations().values().forEach(destinationRelations::addAll);
    }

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
      count();
      if (id == target.relationId() || destinationRelations.contains(id)) {
        var ways = new HashSet<Long>();
        for (Member m : members) {
          if (m.type().equals("way")) {
            ways.add(m.ref());
          }
        }
        boundaryWayIds.addAll(ways);
        if (id == target.relationId()) {
          provinceWays.addAll(ways);
        } else {
          destinationWays.put(id, ways);
        }
        return;
      }
      if (!CategoryMapping.looksLikePoi(tags)) {
        return;
      }
      read++;
      var skip = precheck(new OsmRef(OsmRef.Type.RELATION, id), tags);
      if (skip != null) {
        skip(skip.reason());
        return;
      }
      // Relation POI không được nạp; chỉ đếm khi một thành viên của nó nằm trong Province.
      for (Member m : members) {
        if (m.type().equals("way")) {
          relationProbeWay.put(m.ref(), id);
          return;
        }
        if (m.type().equals("node")) {
          relationProbeNode.put(id, m.ref());
          neededNodes.add(m.ref());
          return;
        }
      }
    }
  }

  private final class WayPass implements PbfVisitor {
    @Override
    public boolean wantsNodes() {
      return false;
    }

    @Override
    public boolean wantsRelations() {
      return false;
    }

    @Override
    public void way(long id, long[] nodeRefs, Map<String, String> tags) {
      count();
      if (boundaryWayIds.contains(id)) {
        boundaryWayRefs.put(id, nodeRefs);
        neededNodes.addAll(nodeRefs);
      }
      Long relation = relationProbeWay.get(id);
      if (relation != null && nodeRefs.length > 0) {
        relationProbeNode.put(relation, nodeRefs[0]);
        neededNodes.add(nodeRefs[0]);
      }
      if (!CategoryMapping.looksLikePoi(tags)) {
        return;
      }
      read++;
      var skip = precheck(new OsmRef(OsmRef.Type.WAY, id), tags);
      if (skip != null) {
        skip(skip.reason());
        return;
      }
      wayPois.add(new WayPoi(id, nodeRefs, Map.copyOf(tags)));
      neededNodes.addAll(nodeRefs);
    }
  }

  private final class NodePass implements PbfVisitor {
    @Override
    public boolean wantsWays() {
      return false;
    }

    @Override
    public boolean wantsRelations() {
      return false;
    }

    @Override
    public void node(long id, double lat, double lon, Map<String, String> tags) {
      count();
      int i = Arrays.binarySearch(nodeIds, id);
      if (i >= 0) {
        nodeLat[i] = lat;
        nodeLon[i] = lon;
      }
      if (!CategoryMapping.looksLikePoi(tags)) {
        return;
      }
      read++;
      var result =
          IngestCandidate.normalize(
              new OsmRef(OsmRef.Type.NODE, id), tags, new Coordinates(lat, lon));
      switch (result) {
        case IngestCandidate.Accepted a -> nodePois.add(a.candidate());
        case IngestCandidate.Skipped s -> skip(s.reason());
      }
    }
  }

  /** Danh sách {@code long} tăng dần kích thước, tránh boxing. */
  static final class LongList {
    private long[] values = new long[1024];
    private int size;

    void add(long value) {
      if (size == values.length) {
        values = Arrays.copyOf(values, size * 2);
      }
      values[size++] = value;
    }

    void addAll(long[] more) {
      for (long v : more) {
        add(v);
      }
    }

    long[] sortedDistinct() {
      long[] copy = Arrays.copyOf(values, size);
      Arrays.sort(copy);
      int n = 0;
      for (int i = 0; i < copy.length; i++) {
        if (n == 0 || copy[n - 1] != copy[i]) {
          copy[n++] = copy[i];
        }
      }
      return Arrays.copyOf(copy, n);
    }
  }
}
