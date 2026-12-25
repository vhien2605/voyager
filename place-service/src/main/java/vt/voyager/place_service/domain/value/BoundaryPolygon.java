package vt.voyager.place_service.domain.value;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;
import java.util.function.LongFunction;
import vt.voyager.place_service.domain.exception.IngestFailedException;

/**
 * Đa giác ranh giới ghép từ các way của một relation (ADR-011). Ring inner không cần phân biệt:
 * kiểm điểm theo quy tắc chẵn lẻ trên mọi ring nên lỗ tự bị loại trừ. Điểm đúng trên cạnh cho
 * kết quả xác định nhưng không đảm bảo là trong hay ngoài (EC-005).
 */
public final class BoundaryPolygon {
  private final List<double[][]> rings; // mỗi ring: [lat[], lon[]]
  private final double minLat;
  private final double maxLat;
  private final double minLon;
  private final double maxLon;

  private BoundaryPolygon(List<double[][]> rings) {
    this.rings = List.copyOf(rings);
    double aMin = Double.MAX_VALUE, aMax = -Double.MAX_VALUE, oMin = Double.MAX_VALUE, oMax = -Double.MAX_VALUE;
    for (double[][] ring : rings) {
      for (int i = 0; i < ring[0].length; i++) {
        aMin = Math.min(aMin, ring[0][i]);
        aMax = Math.max(aMax, ring[0][i]);
        oMin = Math.min(oMin, ring[1][i]);
        oMax = Math.max(oMax, ring[1][i]);
      }
    }
    minLat = aMin;
    maxLat = aMax;
    minLon = oMin;
    maxLon = oMax;
  }

  /**
   * Ghép các way (dãy node id) thành ring khép kín, nối theo node đầu và cuối trùng nhau, kể cả
   * way đảo chiều. Way còn thừa không khép được, hoặc node thiếu toạ độ, thì ném
   * {@link IngestFailedException} mã {@code BOUNDARY_INCOMPLETE}.
   */
  public static BoundaryPolygon assemble(List<long[]> ways, LongFunction<Coordinates> coordinates) {
    var pending = new LinkedList<long[]>();
    for (long[] way : ways) {
      if (way.length >= 2) {
        pending.add(way);
      }
    }
    if (pending.isEmpty()) {
      throw incomplete("Ranh giới không có way nào");
    }
    var rings = new ArrayList<double[][]>();
    while (!pending.isEmpty()) {
      var ring = new ArrayList<Long>();
      for (long id : pending.removeFirst()) {
        ring.add(id);
      }
      while (!ring.getFirst().equals(ring.getLast())) {
        long end = ring.getLast();
        long[] next = null;
        boolean reversed = false;
        for (var it = pending.iterator(); it.hasNext(); ) {
          long[] way = it.next();
          if (way[0] == end || way[way.length - 1] == end) {
            next = way;
            reversed = way[0] != end;
            it.remove();
            break;
          }
        }
        if (next == null) {
          throw incomplete("Ranh giới không khép kín ở node " + end);
        }
        long[] ordered = reversed ? reverse(next) : next;
        for (int i = 1; i < ordered.length; i++) {
          ring.add(ordered[i]);
        }
      }
      if (ring.size() < 4) {
        throw incomplete("Ring có ít hơn 3 đỉnh");
      }
      double[] lat = new double[ring.size()];
      double[] lon = new double[ring.size()];
      for (int i = 0; i < ring.size(); i++) {
        Coordinates c = coordinates.apply(ring.get(i));
        if (c == null) {
          throw incomplete("Thiếu toạ độ của node " + ring.get(i));
        }
        lat[i] = c.latitude();
        lon[i] = c.longitude();
      }
      rings.add(new double[][] {lat, lon});
    }
    return new BoundaryPolygon(rings);
  }

  /** Lọc nhanh theo khung bao trước khi kiểm đa giác. */
  public boolean inBoundingBox(double lat, double lon) {
    return lat >= minLat && lat <= maxLat && lon >= minLon && lon <= maxLon;
  }

  /** Ray casting theo kinh độ trên mọi ring: số lần cắt lẻ là ở trong. */
  public boolean contains(double lat, double lon) {
    if (!inBoundingBox(lat, lon)) {
      return false;
    }
    boolean inside = false;
    for (double[][] ring : rings) {
      double[] la = ring[0];
      double[] lo = ring[1];
      for (int i = 0, j = la.length - 1; i < la.length; j = i++) {
        if ((la[i] > lat) != (la[j] > lat)
            && lon < (lo[j] - lo[i]) * (lat - la[i]) / (la[j] - la[i]) + lo[i]) {
          inside = !inside;
        }
      }
    }
    return inside;
  }

  private static long[] reverse(long[] way) {
    long[] copy = Arrays.copyOf(way, way.length);
    for (int i = 0, j = copy.length - 1; i < j; i++, j--) {
      long t = copy[i];
      copy[i] = copy[j];
      copy[j] = t;
    }
    return copy;
  }

  private static IngestFailedException incomplete(String message) {
    return new IngestFailedException("BOUNDARY_INCOMPLETE", message);
  }
}
