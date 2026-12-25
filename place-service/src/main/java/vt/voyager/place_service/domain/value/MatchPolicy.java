package vt.voyager.place_service.domain.value;

import java.util.List;
import java.util.Optional;

/**
 * Khử trùng chặt (ADR-012): áp các luật theo thứ tự, dừng ở luật đầu tiên áp dụng được; mọi ca
 * không chắc là AMBIGUOUS. Luật IN_RUN được áp ở cuối bước SCAN, không ở đây.
 */
public final class MatchPolicy {
  public static final String CONFLICTING_REF = "CONFLICTING_REF";
  public static final String SEED_NAME = "SEED_NAME";
  public static final String MULTIPLE_MATCHES = "MULTIPLE_MATCHES";
  public static final String SIMILAR_NAME = "SIMILAR_NAME";
  public static final String DUPLICATE_IN_SOURCE = "DUPLICATE_IN_SOURCE";

  private final double maxDistanceM;
  private final double similarThreshold;

  public MatchPolicy(double maxDistanceM, double similarThreshold) {
    this.maxDistanceM = maxDistanceM;
    this.similarThreshold = similarThreshold;
  }

  /**
   * @param osmRef ref của candidate, dạng {@code node/1}
   * @param nameKey tên đã fold của candidate
   * @param wikidata mã Q của candidate hoặc {@code null}
   * @param byRef Place mang ref {@code (OSM, osmRef)}
   * @param byWikidata Place mang ref {@code (WIKIDATA, wikidata)}
   * @param seedsSameName Place seed cùng Province có {@code name_key} bằng {@code nameKey}
   * @param nearby Place cùng Province trong khung bao quanh candidate
   */
  public Match decide(
      String osmRef,
      String nameKey,
      Coordinates at,
      String wikidata,
      Optional<NearbyPlace> byRef,
      Optional<NearbyPlace> byWikidata,
      List<NearbyPlace> seedsSameName,
      List<NearbyPlace> nearby) {
    // 1. REF
    if (byRef.isPresent()) {
      return Match.merged(byRef.get().id());
    }
    // 2. WIKIDATA
    if (wikidata != null && byWikidata.isPresent()) {
      NearbyPlace place = byWikidata.get();
      if (place.osmRef() == null) {
        return Match.merged(place.id());
      }
      return Match.ambiguous(CONFLICTING_REF, List.of(place.id()));
    }
    // 3. SEED_NAME
    if (!seedsSameName.isEmpty()) {
      if (seedsSameName.size() == 1) {
        NearbyPlace seed = seedsSameName.getFirst();
        if (seed.osmRef() == null && near(seed, at)) {
          return Match.merged(seed.id());
        }
      }
      return Match.ambiguous(SEED_NAME, seedsSameName.stream().map(NearbyPlace::id).toList());
    }
    // 4. NAME_NEAR
    var sameName = nearby.stream().filter(p -> p.nameKey().equals(nameKey) && near(p, at)).toList();
    if (sameName.size() == 1) {
      return Match.merged(sameName.getFirst().id());
    }
    if (sameName.size() > 1) {
      return Match.ambiguous(MULTIPLE_MATCHES, sameName.stream().map(NearbyPlace::id).toList());
    }
    // 5. SIMILAR_NEAR
    var similar =
        nearby.stream()
            .filter(p -> !p.nameKey().equals(nameKey) && p.similarity() >= similarThreshold && near(p, at))
            .toList();
    if (!similar.isEmpty()) {
      return Match.ambiguous(SIMILAR_NAME, similar.stream().map(NearbyPlace::id).toList());
    }
    return Match.created();
  }

  public double maxDistanceM() {
    return maxDistanceM;
  }

  public boolean near(NearbyPlace place, Coordinates at) {
    return place.coordinates() != null && distanceM(place.coordinates(), at) <= maxDistanceM;
  }

  public boolean near(Coordinates a, Coordinates b) {
    return distanceM(a, b) <= maxDistanceM;
  }

  /** Xấp xỉ equirectangular; sai số không đáng kể ở vài trăm mét (ADR-012). */
  public static double distanceM(Coordinates a, Coordinates b) {
    double lat1 = Math.toRadians(a.latitude());
    double lat2 = Math.toRadians(b.latitude());
    double x = Math.toRadians(b.longitude() - a.longitude()) * Math.cos((lat1 + lat2) / 2);
    double y = lat2 - lat1;
    return Math.sqrt(x * x + y * y) * 6_371_000d;
  }
}
