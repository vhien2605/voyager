package vt.voyager.trip_service.adapter.outbound.client;

import java.util.ArrayList;
import java.util.List;
import vt.voyager.trip_service.domain.value.Coordinates;

/** Thuật toán polyline của Google với độ chính xác 6 chữ số (định dạng {@code polyline6} của OSRM). */
public final class Polyline6 {
  private static final double SCALE = 1e6;

  private Polyline6() {}

  public static String encode(Coordinates... points) {
    var out = new StringBuilder();
    long lastLat = 0;
    long lastLng = 0;
    for (Coordinates p : points) {
      long lat = Math.round(p.latitude() * SCALE);
      long lng = Math.round(p.longitude() * SCALE);
      write(out, lat - lastLat);
      write(out, lng - lastLng);
      lastLat = lat;
      lastLng = lng;
    }
    return out.toString();
  }

  public static List<Coordinates> decode(String text) {
    var out = new ArrayList<Coordinates>();
    int[] at = {0};
    long lat = 0;
    long lng = 0;
    while (at[0] < text.length()) {
      lat += read(text, at);
      lng += read(text, at);
      out.add(new Coordinates(lat / SCALE, lng / SCALE));
    }
    return out;
  }

  private static void write(StringBuilder out, long delta) {
    long value = delta < 0 ? ~(delta << 1) : delta << 1;
    while (value >= 0x20) {
      out.append((char) ((0x20 | (value & 0x1f)) + 63));
      value >>= 5;
    }
    out.append((char) (value + 63));
  }

  private static long read(String text, int[] at) {
    long result = 0;
    int shift = 0;
    int b;
    do {
      b = text.charAt(at[0]++) - 63;
      result |= (long) (b & 0x1f) << shift;
      shift += 5;
    } while (b >= 0x20);
    return (result & 1) != 0 ? ~(result >> 1) : result >> 1;
  }
}
