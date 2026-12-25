package vt.voyager.place_service.domain.value;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/**
 * Place ID tái lập được cho Place nạp từ OSM (ADR-014, RULE-21): UUID v5 theo RFC 9562 (SHA-1)
 * với namespace cố định của Voyager và tên {@code osm:<type>/<id>}. Place ID vẫn là UUID của
 * Voyager, không phải mã OSM.
 */
public final class PlaceIdV5 {
  /** Cố định từ 2026-12-26; không bao giờ đổi. */
  public static final UUID OSM_NAMESPACE = UUID.fromString("6f1c1b2e-6a52-5e0b-9a33-5d1f0c7e0a11");

  private PlaceIdV5() {}

  public static PlaceId of(OsmRef ref) {
    return new PlaceId(uuidV5(OSM_NAMESPACE, "osm:" + ref));
  }

  static UUID uuidV5(UUID namespace, String name) {
    MessageDigest sha1;
    try {
      sha1 = MessageDigest.getInstance("SHA-1");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
    sha1.update(
        ByteBuffer.allocate(16)
            .putLong(namespace.getMostSignificantBits())
            .putLong(namespace.getLeastSignificantBits())
            .array());
    byte[] hash = sha1.digest(name.getBytes(StandardCharsets.UTF_8));
    hash[6] = (byte) ((hash[6] & 0x0f) | 0x50); // version 5
    hash[8] = (byte) ((hash[8] & 0x3f) | 0x80); // variant RFC 9562
    ByteBuffer bytes = ByteBuffer.wrap(hash, 0, 16);
    return new UUID(bytes.getLong(), bytes.getLong());
  }
}
