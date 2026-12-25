package vt.voyager.community_service.adapter.inbound.restful.dto.response;

import java.util.List;
import java.util.UUID;

/** Thẻ không xem được chỉ có mã đã hỏi, không gì khác. */
public record PostCardsResponse(List<Card> items) {

  public record Card(UUID id, boolean available, PostResponse post) {}
}
