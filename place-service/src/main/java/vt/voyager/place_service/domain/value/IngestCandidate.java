package vt.voyager.place_service.domain.value;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * POI OSM đã chuẩn hoá, chưa gộp vào danh mục (FR-006). Dữ liệu ngoài là đầu vào không tin cậy
 * (RULE-09): tên, địa chỉ bị giới hạn độ dài, website chỉ {@code http(s)}, ký tự điều khiển bị bỏ.
 * {@code destinationCode} được gán sau khi kiểm ranh giới. {@code commonsFile} là tên file Commons
 * lấy từ thẻ (place-coverage ADR-020), {@code commonsCategory} là category Commons lấy từ thẻ
 * (ADR-024); cả hai có thể {@code null}.
 */
public record IngestCandidate(
    OsmRef osmRef,
    String name,
    Set<PlaceCategory> categories,
    Coordinates coordinates,
    String address,
    String openingHoursRaw,
    String website,
    String wikidata,
    String destinationCode,
    CommonsFileName commonsFile,
    CommonsCategoryName commonsCategory) {

  public static final int MAX_NAME = 200;
  public static final int MAX_ADDRESS = 300;
  public static final int MAX_WEBSITE = 500;
  private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
  private static final Pattern SPACES = Pattern.compile("\\s+");
  private static final Pattern WEBSITE = Pattern.compile("^https?://\\S+$");
  private static final Pattern QID = Pattern.compile("^Q[1-9][0-9]{0,11}$");

  public IngestCandidate {
    Objects.requireNonNull(osmRef);
    Objects.requireNonNull(name);
    Objects.requireNonNull(coordinates);
    categories = Set.copyOf(categories);
  }

  /** Kết quả chuẩn hoá: một candidate hoặc lý do bỏ qua. */
  public sealed interface Normalized permits Accepted, Skipped {}

  public record Accepted(IngestCandidate candidate) implements Normalized {}

  public record Skipped(SkipReason reason) implements Normalized {}

  public IngestCandidate withDestination(String code) {
    return new IngestCandidate(
        osmRef, name, categories, coordinates, address, openingHoursRaw, website, wikidata, code, commonsFile,
        commonsCategory);
  }

  /** {@code coordinates} {@code null} nghĩa là không xác định được toạ độ (way không có node nào). */
  public static Normalized normalize(OsmRef ref, Map<String, String> tags, Coordinates coordinates) {
    Set<PlaceCategory> categories = CategoryMapping.categories(tags);
    if (categories.isEmpty()) {
      return new Skipped(SkipReason.NO_CATEGORY);
    }
    String name = clean(tags.getOrDefault("name:vi", tags.get("name")));
    if (name == null) {
      return new Skipped(SkipReason.NO_NAME);
    }
    if (name.length() > MAX_NAME || coordinates == null || !valid(coordinates)) {
      return new Skipped(SkipReason.INVALID_DATA);
    }
    String raw = clean(tags.get("opening_hours"));
    String wikidata = tags.get("wikidata");
    return new Accepted(
        new IngestCandidate(
            ref,
            name,
            categories,
            coordinates,
            address(tags),
            raw,
            website(tags),
            wikidata != null && QID.matcher(wikidata).matches() ? wikidata : null,
            null,
            CommonsFileName.fromOsmTags(tags).orElse(null),
            CommonsCategoryName.fromOsmTags(tags).orElse(null)));
  }

  /** Toạ độ của way là trung bình các node có toạ độ; không node nào thì {@code null} (EC-006). */
  public static Coordinates average(List<Coordinates> points) {
    if (points.isEmpty()) {
      return null;
    }
    double lat = 0;
    double lon = 0;
    for (Coordinates c : points) {
      lat += c.latitude();
      lon += c.longitude();
    }
    return new Coordinates(lat / points.size(), lon / points.size());
  }

  private static boolean valid(Coordinates c) {
    return c.latitude() >= -90 && c.latitude() <= 90 && c.longitude() >= -180 && c.longitude() <= 180;
  }

  /** Bỏ ký tự điều khiển, gộp khoảng trắng; rỗng thành {@code null}. */
  static String clean(String raw) {
    if (raw == null) {
      return null;
    }
    String text = SPACES.matcher(CONTROL.matcher(raw).replaceAll("")).replaceAll(" ").strip();
    return text.isEmpty() ? null : text;
  }

  private static String address(Map<String, String> tags) {
    String full = clean(tags.get("addr:full"));
    if (full == null) {
      String house = clean(tags.get("addr:housenumber"));
      String street = clean(tags.get("addr:street"));
      String ward = clean(tags.getOrDefault("addr:subdistrict", tags.get("addr:quarter")));
      String line = clean((house == null ? "" : house) + " " + (street == null ? "" : street));
      full = line == null ? ward : ward == null ? line : line + ", " + ward;
    }
    return full == null || full.length() > MAX_ADDRESS ? null : full;
  }

  private static String website(Map<String, String> tags) {
    String raw = tags.getOrDefault("website", tags.get("contact:website"));
    if (raw == null || raw.length() > MAX_WEBSITE || CONTROL.matcher(raw).find()) {
      return null;
    }
    String trimmed = raw.strip();
    return WEBSITE.matcher(trimmed).matches() ? trimmed : null;
  }
}
