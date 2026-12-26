package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.PostWords;
import vt.voyager.community_service.domain.value.SearchQuery;

/** TC-002: cùng bộ câu mẫu với recommend-service. */
class PostWordsTest {

  @Test
  void theSharedSamplesGiveTheSameWords() throws IOException {
    try (var file = getClass().getResourceAsStream("/post-words.json")) {
      for (JsonNode sample : JsonMapper.builder().build().readTree(file.readAllBytes())) {
        var text = sample.path("text").asString();
        assertThat(PostWords.of(text).words())
            .as(text)
            .containsExactlyElementsOf(
                sample.path("words").valueStream().map(JsonNode::asString).toList());
      }
    }
  }

  @Test
  void aWordLongerThan400CodePointsIsIgnored() {
    assertThat(PostWords.of("a".repeat(400) + " " + "b".repeat(401)).words())
        .containsExactly("a".repeat(400));
  }

  @Test
  void aPostMatchesOnlyWithEveryWordWhole() {
    var words = PostWords.of("Đà Nẵng mùa hè");

    assertThat(words.containsAll(List.of("nang", "da"))).isTrue();
    assertThat(words.containsAll(List.of("da", "lat"))).isFalse();
    assertThat(words.containsAll(List.of("nan"))).isFalse();
  }

  @Test
  void aQueryKeepsItsFirstTenDifferentWords() {
    var typed =
        "  w1 W1 "
            + IntStream.rangeClosed(2, 12).mapToObj(i -> "w" + i).collect(Collectors.joining(" "));

    assertThat(SearchQuery.of(typed).words())
        .containsExactly("w1", "w2", "w3", "w4", "w5", "w6", "w7", "w8", "w9", "w10");
    assertThat(SearchQuery.of("ab").words()).containsExactly("ab");
    assertThat(SearchQuery.of("a".repeat(100)).words()).hasSize(1);
  }

  @Test
  void aQueryOutsideTheRulesIsRefusedWithoutRepeatingIt() {
    for (var typed :
        new String[] {
          null, "", "a", "  a  ", "a".repeat(101), "da\0lat", "da \ud83c", "\udf0a da", "!!! ...", "@[1]"
        }) {
      assertThatThrownBy(() -> SearchQuery.of(typed))
          .as(String.valueOf(typed))
          .isInstanceOf(InvalidFieldException.class)
          .hasMessage("Giá trị không hợp lệ: q");
    }
  }
}
