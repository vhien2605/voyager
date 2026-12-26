package vt.voyager.place_service.domain.photo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.CommonsFileName;

/** RULE-10 (place-coverage): chuẩn hoá tên file Commons; phần thẻ OSM nằm ở TC-004. */
class CommonsFileNameTest {

  @Test
  void normalisesTitles() {
    assertThat(CommonsFileName.parse("File:Cau_Rong.JPG")).hasValueSatisfying(n -> assertThat(n.title()).isEqualTo("Cau Rong.JPG"));
    assertThat(CommonsFileName.parse("file:Ch%C3%B9a_C%E1%BA%A7u.jpg")).map(CommonsFileName::title).hasValue("Chùa Cầu.jpg");
    assertThat(CommonsFileName.parse("Nhà (cổ), Hội An.jpeg")).map(CommonsFileName::title).hasValue("Nhà (cổ), Hội An.jpeg");
    assertThat(CommonsFileName.parse("  X.webp ")).map(CommonsFileName::title).hasValue("X.webp");
    assertThat(CommonsFileName.parse("A.png").orElseThrow().pageTitle()).isEqualTo("File:A.png");
  }

  @Test
  void rejectsInvalidTitles() {
    for (String raw :
        new String[] {
          null, "", "File:", "a.pdf", "a.tif", "a|b.jpg", "a#b.jpg", "a<b>.jpg", "a[b].jpg", "a{b}.jpg", "a\u0001.jpg",
          "x".repeat(237) + ".jpg", "Category:Hoi An", "bad%zz.jpg"
        }) {
      assertThat(CommonsFileName.parse(raw)).as(String.valueOf(raw)).isEmpty();
    }
    assertThat(CommonsFileName.parse("x".repeat(236) + ".jpg")).isPresent();
  }

  // ---- TC-004: tên file từ thẻ OSM ----

  static Optional<String> fromTags(String... kv) {
    var tags = new java.util.HashMap<String, String>();
    for (int i = 0; i < kv.length; i += 2) tags.put(kv[i], kv[i + 1]);
    return CommonsFileName.fromOsmTags(tags).map(CommonsFileName::title);
  }

  @Test
  void readsFileNamesFromOsmTags() {
    assertThat(fromTags("wikimedia_commons", "File:Cau Rong.jpg")).hasValue("Cau Rong.jpg");
    assertThat(fromTags("wikimedia_commons", "File:Cau_Rong.JPG")).hasValue("Cau Rong.JPG");
    assertThat(fromTags("image", "https://commons.wikimedia.org/wiki/File:Ch%C3%B9a_C%E1%BA%A7u.jpg")).hasValue("Chùa Cầu.jpg");
    assertThat(fromTags("image", "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/X_y.png/500px-X_y.png")).hasValue("X y.png");
    assertThat(fromTags("image", "https://upload.wikimedia.org/wikipedia/commons/a/ab/X_y.webp")).hasValue("X y.webp");
    assertThat(fromTags("wikimedia_commons", "File:Nhà (cổ), Hội An.jpg")).hasValue("Nhà (cổ), Hội An.jpg");
    assertThat(fromTags("wikimedia_commons", "file:lower.jpg")).hasValue("lower.jpg");
    assertThat(fromTags("wikimedia_commons", "File:A.jpg", "image", "https://commons.wikimedia.org/wiki/File:B.jpg")).hasValue("A.jpg");
    assertThat(fromTags("wikimedia_commons", "Category:Hoi An", "image", "https://commons.wikimedia.org/wiki/File:B.jpg")).hasValue("B.jpg");
  }

  @Test
  void ignoresTagsThatAreNotCommonsFiles() {
    assertThat(fromTags("image", "https://example.com/a.jpg")).isEmpty();
    assertThat(fromTags("image", "http://commons.wikimedia.org/wiki/File:A.jpg")).isEmpty();
    assertThat(fromTags("image", "https://upload.wikimedia.org/wikipedia/en/a/ab/A.jpg")).isEmpty();
    assertThat(fromTags("wikimedia_commons", "Category:Hoi An")).isEmpty();
    assertThat(fromTags("wikimedia_commons", "File:a.pdf")).isEmpty();
    assertThat(fromTags("wikimedia_commons", "File:a|b.jpg")).isEmpty();
    assertThat(fromTags("wikimedia_commons", "File:" + "x".repeat(241) + ".jpg")).isEmpty();
    assertThat(fromTags("wikimedia_commons", "Cau Rong.jpg")).isEmpty();
    assertThat(fromTags()).isEmpty();
  }

  @Test
  void readsFileNamesFromWikidataImageUrls() {
    assertThat(CommonsFileName.fromWikidataUrl("http://commons.wikimedia.org/wiki/Special:FilePath/Ch%C3%B9a%20C%E1%BA%A7u.jpg"))
        .map(CommonsFileName::title)
        .hasValue("Chùa Cầu.jpg");
    assertThat(CommonsFileName.fromWikidataUrl("https://commons.wikimedia.org/wiki/Special:FilePath/A_b.png"))
        .map(CommonsFileName::title)
        .hasValue("A b.png");
    assertThat(CommonsFileName.fromWikidataUrl("http://example.com/x.jpg")).isEmpty();
    assertThat(CommonsFileName.fromWikidataUrl("http://commons.wikimedia.org/wiki/Special:FilePath/x.tif")).isEmpty();
    assertThat(CommonsFileName.fromWikidataUrl(null)).isEmpty();
  }
}
