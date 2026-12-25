package vt.voyager.place_service.domain.value;

import java.net.URI;
import java.util.UUID;

/** Một ảnh đã được khoá để job xử lý. */
public record PhotoImportTask(
    UUID photoId,
    PlaceId placeId,
    boolean removed,
    URI thumbSource,
    URI displaySource,
    String thumbKey,
    String displayKey) {

  /** Key của object trong bucket: {@code places/<placeId>/<photoId>-thumb|-display}. */
  public String keyFor(String size) {
    return "places/" + placeId + "/" + photoId + "-" + size;
  }
}
