package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.SearchCursor;
import vt.voyager.community_service.domain.value.SearchHit;

/**
 * {@code people} là người gửi của các tin và {@code faces} của các cuộc trả về, mỗi người một lần;
 * {@code next} null là hết.
 */
public record SearchResult(
    List<ConversationList.Item> conversations,
    List<Hit> messages,
    List<Person> people,
    SearchCursor next) {

  public record Hit(ConversationList.Item conversation, SearchHit message, String snippet) {}
}
