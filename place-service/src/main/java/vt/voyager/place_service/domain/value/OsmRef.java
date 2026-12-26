package vt.voyager.place_service.domain.value;

import java.util.Objects;

/** Mã một phần tử OSM, dạng {@code node/123}, {@code way/4}, {@code relation/5} (RULE-04). */
public record OsmRef(Type type, long id) {
  public enum Type {
    NODE("node"),
    WAY("way"),
    RELATION("relation");

    private final String prefix;

    Type(String prefix) {
      this.prefix = prefix;
    }

    public String prefix() {
      return prefix;
    }
  }

  public OsmRef {
    Objects.requireNonNull(type);
    if (id <= 0) {
      throw new IllegalArgumentException("Mã OSM phải dương");
    }
  }

  public static OsmRef parse(String raw) {
    int slash = raw.indexOf('/');
    if (slash > 0) {
      String prefix = raw.substring(0, slash);
      for (Type type : Type.values()) {
        if (type.prefix.equals(prefix)) {
          try {
            return new OsmRef(type, Long.parseLong(raw.substring(slash + 1)));
          } catch (NumberFormatException e) {
            break;
          }
        }
      }
    }
    throw new IllegalArgumentException("Mã OSM không hợp lệ: " + raw);
  }

  @Override
  public String toString() {
    return type.prefix + "/" + id;
  }
}
