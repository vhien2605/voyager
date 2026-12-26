package vt.voyager.place_service.domain.photo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.CommonsCategoryName;

/** TC-018, RULE-20 (place-coverage): tên category Commons. */
class CommonsCategoryNameTest {

  @Test
  void normalisesCategoryNames() {
    assertThat(CommonsCategoryName.parse("Category:Dragon_Bridge_(Danang)")).map(CommonsCategoryName::title).hasValue("Dragon Bridge (Danang)");
    assertThat(CommonsCategoryName.parse("category:Hoi%20An")).map(CommonsCategoryName::title).hasValue("Hoi An");
    assertThat(CommonsCategoryName.parse("Hai Van Pass")).map(CommonsCategoryName::title).hasValue("Hai Van Pass");
    assertThat(CommonsCategoryName.parse("Hai Van Pass").orElseThrow().pageTitle()).isEqualTo("Category:Hai Van Pass");
  }

  @Test
  void rejectsInvalidNames() {
    for (String raw : new String[] {null, "", "Category:", "Category:a|b", "Category:" + "x".repeat(241), "a#b", "a\u0002", "bad%zz"}) {
      assertThat(CommonsCategoryName.parse(raw)).as(String.valueOf(raw)).isEmpty();
    }
    assertThat(CommonsCategoryName.parse("Category:" + "x".repeat(240))).isPresent();
  }

  @Test
  void readsOnlyCategoryTagsFromOsm() {
    assertThat(CommonsCategoryName.fromOsmTags(Map.of("wikimedia_commons", "Category:Lô_Lô_Chải")))
        .map(CommonsCategoryName::title)
        .hasValue("Lô Lô Chải");
    assertThat(CommonsCategoryName.fromOsmTags(Map.of("wikimedia_commons", "File:A.jpg"))).isEmpty();
    assertThat(CommonsCategoryName.fromOsmTags(Map.of("wikimedia_commons", "Hoi An"))).isEmpty();
    assertThat(CommonsCategoryName.fromOsmTags(Map.of())).isEmpty();
  }
}
