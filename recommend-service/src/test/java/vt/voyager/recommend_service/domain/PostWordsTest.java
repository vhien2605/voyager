package vt.voyager.recommend_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.recommend_service.domain.value.PostWords;

/** TC-002: cùng bộ câu mẫu với community-service. */
class PostWordsTest {

  @Test
  void theSharedSamplesGiveTheSameWords() throws IOException {
    try (var file = getClass().getResourceAsStream("/post-words.json")) {
      for (JsonNode sample : JsonMapper.builder().build().readTree(file.readAllBytes())) {
        var expected = new ArrayList<String>();
        sample.required("words").forEach(it -> expected.add(it.asString()));
        String text = sample.required("text").asString();

        assertThat(PostWords.of(text).words()).as(text).isEqualTo(expected);
      }
    }
  }

  @Test
  void aWordLongerThanFourHundredCodePointsIsIgnored() {
    String longest = "a".repeat(400);

    assertThat(PostWords.of(longest + " " + longest + "a b").words())
        .isEqualTo(List.of(longest, "b"));
  }
}
