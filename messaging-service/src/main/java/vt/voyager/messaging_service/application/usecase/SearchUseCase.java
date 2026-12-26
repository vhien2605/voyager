package vt.voyager.messaging_service.application.usecase;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import vt.voyager.messaging_service.application.dto.ConversationList;
import vt.voyager.messaging_service.application.dto.ConversationSummary;
import vt.voyager.messaging_service.application.dto.ConversationTitle;
import vt.voyager.messaging_service.application.dto.SearchHit;
import vt.voyager.messaging_service.application.dto.SearchResult;
import vt.voyager.messaging_service.application.port.inbound.SearchPort;
import vt.voyager.messaging_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.messaging_service.application.port.outbound.MessageIndexPort;
import vt.voyager.messaging_service.application.port.outbound.SearchQueryPort;
import vt.voyager.messaging_service.domain.exception.DependencyUnavailableException;
import vt.voyager.messaging_service.domain.exception.NotFoundException;
import vt.voyager.messaging_service.domain.port.UserDirectoryPort;
import vt.voyager.messaging_service.domain.repository.ConversationRepository;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.Person;
import vt.voyager.messaging_service.domain.value.SearchCursor;
import vt.voyager.messaging_service.domain.value.SearchTerm;
import vt.voyager.messaging_service.domain.value.UserId;

@RequiredArgsConstructor
public class SearchUseCase implements SearchPort {
  private static final int PAGE = 20;
  private static final int MAX_CONVERSATIONS = 20;

  private final ConversationRepository conversations;
  private final ConversationQueryPort conversationQuery;
  private final SearchQueryPort search;
  private final MessageIndexPort index;
  private final UserDirectoryPort directory;

  @Override
  public SearchResult search(UUID me, String q, UUID conversationId, SearchCursor after) {
    var term = SearchTerm.of(q);
    var user = new UserId(me);
    if (conversationId != null && !conversations.isMember(new ConversationId(conversationId), user)) {
      throw new NotFoundException();
    }
    var all = conversationId == null ? search.titles(user) : List.<ConversationTitle>of();
    var scope =
        conversationId == null
            ? all.stream().map(ConversationTitle::id).toList()
            : List.of(conversationId);
    List<SearchCursor> found = List.of();
    boolean unavailable = false;
    try {
      // Lấy dư một dòng để biết còn trang sau.
      found = scope.isEmpty() ? found : index.find(term, scope, after, PAGE + 1);
    } catch (DependencyUnavailableException e) {
      // Nơi tìm kiếm ngừng thì tìm theo tên cuộc trò chuyện vẫn chạy.
      unavailable = true;
    }
    // Search index có thể chậm hơn tin gốc: đọc lại từ tin gốc nên tin vừa thu hồi không hiện.
    var hits = search.messages(found.stream().limit(PAGE).toList());
    var titles = after == null ? all : List.<ConversationTitle>of();
    var senders = hits.stream().map(SearchHit::senderId).distinct().toList();
    var hitIds = hits.stream().map(SearchHit::conversationId).distinct().toList();
    var summaries = new HashMap<UUID, ConversationSummary>();
    // Không tìm theo tên thì đọc dòng tóm tắt trước, để hỏi tên mọi người chỉ trong một lượt.
    if (titles.isEmpty()) {
      load(user, hitIds, summaries);
    }
    var asked =
        Stream.of(
                titles.stream().map(ConversationTitle::peer),
                summaries.values().stream().map(ConversationSummary::peer),
                summaries.values().stream().flatMap(it -> it.faces().stream()),
                senders.stream())
            .flatMap(Function.identity())
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    var names = new HashMap<>(directory.find(asked));
    var named =
        titles.stream()
            .filter(it -> matches(term, it, names))
            .limit(MAX_CONVERSATIONS)
            .map(ConversationTitle::id)
            .toList();
    load(user, Stream.concat(named.stream(), hitIds.stream()).distinct().toList(), summaries);
    var faces = summaries.values().stream().flatMap(it -> it.faces().stream()).distinct().toList();
    // Trang đầu chỉ biết faces sau khi đọc dòng tóm tắt. Ai đã hỏi mà không có tên thì không hỏi
    // lại, để user-service treo không bị chờ thêm vì họ.
    var unasked = faces.stream().filter(it -> !asked.contains(it)).toList();
    if (!unasked.isEmpty()) {
      names.putAll(directory.find(unasked));
    }
    Function<ConversationSummary, ConversationList.Item> item =
        it ->
            new ConversationList.Item(
                it,
                it.peer() == null
                    ? null
                    : names.getOrDefault(it.peer(), Person.unknown(it.peer())));
    // Rời nhóm giữa hai câu lệnh thì không còn dòng tóm tắt: bỏ luôn tin đó.
    return new SearchResult(
        named.stream().map(summaries::get).filter(Objects::nonNull).map(item).toList(),
        hits.stream()
            .filter(it -> summaries.containsKey(it.conversationId()))
            .map(
                it ->
                    new SearchResult.Hit(
                        item.apply(summaries.get(it.conversationId())),
                        it,
                        term.snippet(it.text())))
            .toList(),
        Stream.concat(senders.stream(), faces.stream())
            .distinct()
            .map(it -> names.getOrDefault(it, Person.unknown(it)))
            .toList(),
        // Theo dòng cuối của Search index, không theo tin cuối còn hiện được: không sót tin nào.
        found.size() > PAGE ? found.get(PAGE - 1) : null,
        unavailable);
  }

  private void load(UserId user, List<UUID> ids, Map<UUID, ConversationSummary> into) {
    var missing = ids.stream().filter(it -> !into.containsKey(it)).toList();
    if (!missing.isEmpty()) {
      conversationQuery.summaries(user, missing).forEach(it -> into.put(it.id(), it));
    }
  }

  private static boolean matches(
      SearchTerm term, ConversationTitle title, Map<UserId, Person> names) {
    if (title.peer() == null) {
      return term.matches(title.name());
    }
    var peer = names.get(title.peer());
    return peer != null && (term.matches(peer.displayName()) || term.matches(peer.username()));
  }
}
