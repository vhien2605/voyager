package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.value.ConversationSummary;
import vt.voyager.community_service.domain.value.PageCursor;
import vt.voyager.community_service.domain.value.Person;

/** {@code next} null là hết. */
public record ConversationList(List<Item> items, PageCursor next) {

  /** {@code peer} null ở nhóm. */
  public record Item(ConversationSummary summary, Person peer) {}
}
