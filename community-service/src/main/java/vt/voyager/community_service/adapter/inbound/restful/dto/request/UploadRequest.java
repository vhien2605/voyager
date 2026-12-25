package vt.voyager.community_service.adapter.inbound.restful.dto.request;

import java.util.List;

/** Luật về số file, loại và cỡ nằm ở domain. */
public record UploadRequest(List<File> files) {

  public record File(String kind, String contentType, Long size) {}
}
