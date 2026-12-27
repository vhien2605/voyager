package vt.voyager.trip_service.adapter.inbound.restful.dto.response;

import vt.voyager.trip_service.domain.value.Photo;

public record PhotoResponse(
    String thumbnailUrl,
    String displayUrl,
    String author,
    String license,
    String licenseUrl,
    String sourceUrl) {
  public static PhotoResponse of(Photo p) {
    return p == null
        ? null
        : new PhotoResponse(
            p.thumbnailUrl(), p.displayUrl(), p.author(), p.license(), p.licenseUrl(), p.sourceUrl());
  }
}
