package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-011: khớp một phần của từ, không kể dấu, chỉ trong các cuộc được đưa, lật trang đủ. */
class MessageIndexIntegrationTest extends SearchTestSupport {

  @Test
  void findsPartOfAWordWhateverTheCaseAndAccents() {
    var chat = UUID.randomUUID();
    var pho = MESSAGING.send(chat, 1, "Phở Hiếm ở ĐƯỜNG Láng");
    var sea = MESSAGING.send(chat, 2, "đi biển không?");
    sync.reconcile();

    for (String q : new String[] {"pho hiem", "PHỞ HIẾM", "hiếm", "ho hie", "duong", "đường"}) {
      assertThat(find(q, chat)).as(q).containsExactly(pho.id());
    }
    // Hai ký tự: đúng một cụm, ở giữa từ cũng được.
    assertThat(find("ie", chat)).containsExactlyInAnyOrder(pho.id(), sea.id());
    assertThat(find("bi", chat)).containsExactly(sea.id());
    assertThat(find("en", chat)).containsExactly(sea.id());
    // Phải liền nhau và đúng thứ tự.
    assertThat(find("hiem pho", chat)).isEmpty();
    assertThat(find("phohiem", chat)).isEmpty();
    assertThat(find("zz", chat)).isEmpty();
  }

  @Test
  void specialCharactersEmojiAndALongTermMatchLiterally() {
    var chat = UUID.randomUUID();
    var symbols = MESSAGING.send(chat, 1, "giá 100% (rẻ) a*b?c \\ \"x\" _y_");
    var emoji = MESSAGING.send(chat, 2, "vui quá 😀😀 nhé");
    String longTerm = "abcdefghij".repeat(10);
    var longOne = MESSAGING.send(chat, 3, "bắt đầu " + longTerm + " kết thúc");
    sync.reconcile();

    for (String q : new String[] {"100%", "(rẻ)", "a*b?c", "\\ \"x\"", "_y", "0%"}) {
      assertThat(find(q, chat)).as(q).containsExactly(symbols.id());
    }
    assertThat(find("😀😀", chat)).containsExactly(emoji.id());
    assertThat(find("á 😀", chat)).containsExactly(emoji.id());
    assertThat(find("**", chat)).isEmpty();
    assertThat(find(longTerm, chat)).containsExactly(longOne.id());
  }

  @Test
  void onlyTheGivenConversations() {
    var mine = UUID.randomUUID();
    var other = UUID.randomUUID();
    var a = MESSAGING.send(mine, 1, "hẹn gặp");
    MESSAGING.send(other, 1, "hẹn gặp");
    sync.reconcile();

    assertThat(find("hen", mine)).containsExactly(a.id());
    assertThat(find("hen")).isEmpty();
    var many = new UUID[10_000];
    for (int i = 0; i < many.length; i++) {
      many[i] = UUID.randomUUID();
    }
    many[9_999] = mine;
    assertThat(find("hen", many)).containsExactly(a.id());
  }

  @Test
  void pagingGoesNewestFirstWithoutLossOrRepeat() {
    var one = UUID.randomUUID();
    var two = UUID.randomUUID();
    var base = Instant.parse("2026-12-26T08:00:00Z");
    var sent = new ArrayList<FakeMessagingService.Source>();
    for (int i = 1; i <= 25; i++) {
      // Nhiều tin cùng một giờ, ở hai cuộc: thứ tự còn lại theo cuộc rồi số tin.
      var at = base.plusMillis(i / 4);
      for (var chat : new UUID[] {one, two}) {
        sent.add(MESSAGING.messages.get(MESSAGING.send(chat, i, "họp nhóm", at)));
      }
    }
    sync.reconcile();
    indexed();

    var found = new ArrayList<String>();
    Object after = null;
    for (int page = 0; page < 20; page++) {
      var request = request("hop", 7, one, two);
      request.put("after", after);
      var response = search(request);
      assertThat(response.statusCode()).isEqualTo(200);
      JsonNode items = json.readTree(response.body()).path("items");
      if (items.isEmpty()) {
        break;
      }
      items.forEach(
          it -> found.add(it.path("conversationId").asString() + ":" + it.path("seq").asLong()));
      after = items.get(items.size() - 1);
    }

    assertThat(found)
        .containsExactlyElementsOf(
            sent.stream()
                .sorted(
                    Comparator.comparing(FakeMessagingService.Source::sentAt)
                        .thenComparing(it -> it.key().conversationId().toString())
                        .thenComparing(it -> it.key().seq())
                        .reversed())
                .map(it -> it.key().id())
                .toList());
  }

  @Test
  void theIndexKeepsNoOriginalText() throws Exception {
    var chat = UUID.randomUUID();
    var key = MESSAGING.send(chat, 1, "Chữ Gốc");
    sync.reconcile();

    var stored = elasticsearch.get(g -> g.index("messages").id(key.id()), java.util.Map.class);
    assertThat(stored.found()).isTrue();
    assertThat(stored.source()).isNull();
    var mapping = elasticsearch.indices().getMapping(g -> g.index("messages"));
    var record = mapping.mappings().get("messages-v1").mappings();
    assertThat(record.source().enabled()).isFalse();
    assertThat(record.dynamic().jsonValue()).isEqualTo("strict");
  }
}
