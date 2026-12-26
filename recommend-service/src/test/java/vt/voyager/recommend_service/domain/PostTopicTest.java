package vt.voyager.recommend_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.recommend_service.domain.value.PostTopic;
import vt.voyager.recommend_service.domain.value.TopicWords;

/** TC-013, NFR-007. */
class PostTopicTest {

  private static Set<PostTopic> of(String text, String... hashtags) {
    return TopicWords.topics(text, List.of(hashtags));
  }

  @Test
  void wordsMatchWholeAndWithTheirAccents() {
    assertThat(of("Sáng ra BIỂN tắm")).containsExactly(PostTopic.BEACH);
    assertThat(of("Đường biên giới")).isEmpty();
    assertThat(of("di bien")).isEmpty();
    assertThat(of("Nhớ thương")).isEmpty();
    assertThat(of(Normalizer.normalize("cà phê sáng", Normalizer.Form.NFD)))
        .containsExactly(PostTopic.CAFE);
  }

  @Test
  void excludedPhrasesDoNotCountButTheRestOfTheTextStillDoes() {
    assertThat(of("Chụp được cái biển số")).isEmpty();
    assertThat(of("Biển báo ven biển")).containsExactly(PostTopic.BEACH);
    assertThat(of("Đi chợ đêm")).containsExactly(PostTopic.NIGHTLIFE);
    assertThat(of("Xem lại lịch sử giao dịch")).isEmpty();
  }

  @Test
  void hashtagsMatchExactlyWithoutAccents() {
    assertThat(of("", "bien")).containsExactly(PostTopic.BEACH);
    assertThat(of("", "bienso")).isEmpty();
    assertThat(of("", "cafe", "chodem"))
        .containsExactlyInAnyOrder(PostTopic.CAFE, PostTopic.NIGHTLIFE);
  }

  @Test
  void atLeastEightyFiveOfTheLabelledSentencesAreRight() throws IOException {
    var wrong = new ArrayList<String>();
    int total = 0;
    try (var file = getClass().getResourceAsStream("/post-topics.json")) {
      for (JsonNode sample : JsonMapper.builder().build().readTree(file.readAllBytes())) {
        total++;
        var expected = EnumSet.noneOf(PostTopic.class);
        sample.required("topics").forEach(it -> expected.add(PostTopic.valueOf(it.asString())));
        var tags = new ArrayList<String>();
        sample.required("hashtags").forEach(it -> tags.add(it.asString()));
        var found = TopicWords.topics(sample.required("text").asString(), tags);
        if (!found.equals(expected)) {
          wrong.add(sample.required("text").asString() + " => " + found + ", nhãn " + expected);
        }
      }
    }
    System.out.println("Đúng " + (total - wrong.size()) + "/" + total);
    wrong.forEach(System.out::println);
    assertThat(total).isEqualTo(100);
    assertThat(total - wrong.size()).isGreaterThanOrEqualTo(85);
  }
}
