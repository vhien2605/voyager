package vt.voyager.messaging_service.application.dto;

import java.util.List;
import vt.voyager.messaging_service.domain.value.Person;
import vt.voyager.messaging_service.domain.value.SearchCursor;

/**
 * {@code people} là người gửi của các tin và {@code faces} của các cuộc trả về, mỗi người một lần;
 * {@code next} null là hết; {@code messagesUnavailable} là chỉ tìm được theo tên.
 */
public record SearchResult(
    List<ConversationList.Item> conversations,
    List<Hit> messages,
    List<Person> people,
    SearchCursor next,
    boolean messagesUnavailable) {

  public record Hit(ConversationList.Item conversation, SearchHit message, String snippet) {}
}
