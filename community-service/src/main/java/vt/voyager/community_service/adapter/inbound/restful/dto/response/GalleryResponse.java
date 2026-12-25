package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;

public record GalleryResponse(List<Item> items, String nextCursor) {

  public record Item(long seq, AttachmentResponse attachment) {}
}
