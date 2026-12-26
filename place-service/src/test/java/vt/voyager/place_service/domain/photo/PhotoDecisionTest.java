package vt.voyager.place_service.domain.photo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import vt.voyager.place_service.domain.value.CommonsFile;
import vt.voyager.place_service.domain.value.ExistingPhoto;
import vt.voyager.place_service.domain.value.NewPhoto;
import vt.voyager.place_service.domain.value.PhotoCandidateSource;
import vt.voyager.place_service.domain.value.PhotoDecision;
import vt.voyager.place_service.domain.value.RejectReason;

/** TC-005 (giấy phép, tác giả, host, MIME) và TC-009 (vị trí, giới hạn, chống trùng), place-coverage. */
class PhotoDecisionTest {
  static final List<String> PREFIXES =
      List.of("https://commons.wikimedia.org/", "https://upload.wikimedia.org/");
  static final String PAGE = "https://commons.wikimedia.org/wiki/File:Lung_Cu.jpg";
  static final String ORIGINAL = "https://upload.wikimedia.org/wikipedia/commons/a/ab/Lung_Cu.jpg";
  static final String THUMB =
      "https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Lung_Cu.jpg/500px-Lung_Cu.jpg";
  static final String VUONG =
      "<a href=\"//commons.wikimedia.org/wiki/User:Vuong_Tri_Binh\">Vuong Tri Binh</a>";

  static CommonsFile file(String license, String artist, String mime, int width) {
    return new CommonsFile("Lung Cu.jpg", PAGE, ORIGINAL, THUMB, width, mime, license, false, artist);
  }

  static CommonsFile good() {
    return file("cc-by-sa-4.0", VUONG, "image/jpeg", 4000);
  }

  static PhotoDecision decide(CommonsFile file) {
    return PhotoDecision.decide(file, List.of(), PhotoCandidateSource.OSM_TAG, null, 20, PREFIXES);
  }

  static NewPhoto accepted(PhotoDecision decision) {
    assertThat(decision).isInstanceOf(PhotoDecision.Accept.class);
    return ((PhotoDecision.Accept) decision).photo();
  }

  static RejectReason rejected(PhotoDecision decision) {
    assertThat(decision).isInstanceOf(PhotoDecision.Reject.class);
    return ((PhotoDecision.Reject) decision).reason();
  }

  @Test
  void acceptsCcBySaWithAttributionAndBothSizes() {
    NewPhoto photo = accepted(decide(good()));
    assertThat(photo.author()).isEqualTo("Vuong Tri Binh");
    assertThat(photo.license()).isEqualTo("CC-BY-SA-4.0");
    assertThat(photo.licenseUrl()).isEqualTo("https://creativecommons.org/licenses/by-sa/4.0/");
    assertThat(photo.sourcePageUrl()).isEqualTo(PAGE);
    assertThat(photo.thumbSourceUrl()).contains("/500px-");
    assertThat(photo.displaySourceUrl()).contains("/1280px-").doesNotContain("/500px-");
    assertThat(photo.position()).isEqualTo(10);
  }

  /**
   * Phase Test place-coverage (2026-12-26): Commons thật trả ảnh nhỏ ở {@code thumb.wikimedia.org}
   * và gắn tham số {@code utm_*} vào URL. Tham số bị bỏ trước khi kiểm host và trước khi lưu.
   */
  @Test
  void acceptsTheUrlShapeCommonsReturnsToday_withoutTrackingParameters() {
    String utm = "?utm_source=commons.wikimedia.org&utm_campaign=imageinfo&utm_content=";
    CommonsFile today =
        new CommonsFile(
            "Lung Cu.jpg",
            PAGE,
            ORIGINAL + utm + "original",
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/a/ab/Lung_Cu.jpg/500px-Lung_Cu.jpg"
                + utm
                + "thumbnail",
            4000,
            "image/jpeg",
            "cc-by-sa-4.0",
            false,
            VUONG);
    List<String> prefixes = List.of(PREFIXES.get(0), PREFIXES.get(1), "https://thumb.wikimedia.org/");

    NewPhoto photo =
        accepted(PhotoDecision.decide(today, List.of(), PhotoCandidateSource.OSM_TAG, null, 20, prefixes));

    assertThat(photo.thumbSourceUrl())
        .isEqualTo("https://thumb.wikimedia.org/wikipedia/commons/thumb/a/ab/Lung_Cu.jpg/500px-Lung_Cu.jpg");
    assertThat(photo.displaySourceUrl())
        .isEqualTo("https://thumb.wikimedia.org/wikipedia/commons/thumb/a/ab/Lung_Cu.jpg/1280px-Lung_Cu.jpg");
    // Ảnh nhỏ: bản gốc ≤ 1280 px được dùng làm ảnh lớn, cũng không mang tham số.
    NewPhoto small =
        accepted(
            PhotoDecision.decide(
                new CommonsFile(
                    "Lung Cu.jpg", PAGE, ORIGINAL + utm + "original", today.thumbUrl(), 800,
                    "image/jpeg", "cc-by-sa-4.0", false, VUONG),
                List.of(), PhotoCandidateSource.OSM_TAG, null, 20, prefixes));
    assertThat(small.displaySourceUrl()).isEqualTo(ORIGINAL);
    // Host lạ vẫn bị chặn dù tham số đã bỏ.
    assertThat(rejected(decide(today))).isEqualTo(RejectReason.HOST);
  }

  @Test
  void mapsEveryAllowedLicence() {
    assertThat(accepted(decide(file("cc0", VUONG, "image/jpeg", 4000))))
        .extracting(NewPhoto::license, NewPhoto::licenseUrl)
        .containsExactly("CC0-1.0", "https://creativecommons.org/publicdomain/zero/1.0/");
    String[][] cases = {
      {"cc-by-4.0", "CC-BY-4.0", "https://creativecommons.org/licenses/by/4.0/"},
      {"cc-by-3.0", "CC-BY-3.0", "https://creativecommons.org/licenses/by/3.0/"},
      {"cc-by-2.0", "CC-BY-2.0", "https://creativecommons.org/licenses/by/2.0/"},
      {"cc-by-sa-3.0", "CC-BY-SA-3.0", "https://creativecommons.org/licenses/by-sa/3.0/"},
      {"CC-BY-SA-2.0", "CC-BY-SA-2.0", "https://creativecommons.org/licenses/by-sa/2.0/"},
    };
    for (String[] c : cases) {
      assertThat(accepted(decide(file(c[0], VUONG, "image/png", 4000))))
          .extracting(NewPhoto::license, NewPhoto::licenseUrl)
          .containsExactly(c[1], c[2]);
    }
  }

  @Test
  void smallImagesUseTheOriginalForDisplay() {
    assertThat(accepted(decide(file("cc0", VUONG, "image/webp", 800))).displaySourceUrl()).isEqualTo(ORIGINAL);
    assertThat(accepted(decide(file("cc0", VUONG, "image/webp", 1280))).displaySourceUrl()).isEqualTo(ORIGINAL);
    assertThat(accepted(decide(file("cc0", VUONG, "image/webp", 1281))).displaySourceUrl()).contains("/1280px-");
  }

  @Test
  void rejectsOtherLicences() {
    for (String license : new String[] {"cc-by-nc-4.0", "cc-by-nd-4.0", "pd", "cc-by-2.5", "gfdl", null, ""}) {
      assertThat(rejected(decide(file(license, VUONG, "image/jpeg", 4000)))).as(license).isEqualTo(RejectReason.LICENSE);
    }
    var nonFree = new CommonsFile("Lung Cu.jpg", PAGE, ORIGINAL, THUMB, 4000, "image/jpeg", "cc-by-4.0", true, VUONG);
    assertThat(rejected(decide(nonFree))).isEqualTo(RejectReason.LICENSE);
  }

  @Test
  void authorIsPlainTextAndRequired() {
    for (String artist : new String[] {"", "<span></span>", "  ", null}) {
      assertThat(rejected(decide(file("cc0", artist, "image/jpeg", 4000)))).isEqualTo(RejectReason.NO_AUTHOR);
    }
    assertThat(accepted(decide(file("cc0", "Nguy&#7877;n A", "image/jpeg", 4000))).author()).isEqualTo("Nguyễn A");
    assertThat(accepted(decide(file("cc0", "A &amp; B &#x41;", "image/jpeg", 4000))).author()).isEqualTo("A & B A");
    String longArtist = "<a href=\"x\">Ann</a>\n and   <a href=\"y\">Bob</a> " + "x".repeat(300);
    String author = accepted(decide(file("cc0", longArtist, "image/jpeg", 4000))).author();
    assertThat(author).startsWith("Ann and Bob x").hasSize(200);
  }

  @Test
  void rejectsOtherMediaAndHosts() {
    for (String mime : new String[] {"image/tiff", "image/svg+xml", "application/pdf", null}) {
      assertThat(rejected(decide(file("cc0", VUONG, mime, 4000)))).isEqualTo(RejectReason.UNSUPPORTED_MEDIA);
    }
    var http = new CommonsFile("a.jpg", PAGE, ORIGINAL.replace("https:", "http:"), THUMB, 4000, "image/jpeg", "cc0", false, VUONG);
    assertThat(rejected(decide(http))).isEqualTo(RejectReason.HOST);
    var other = new CommonsFile("a.jpg", PAGE, ORIGINAL, "https://example.org/a.jpg", 4000, "image/jpeg", "cc0", false, VUONG);
    assertThat(rejected(decide(other))).isEqualTo(RejectReason.HOST);
    var page = new CommonsFile("a.jpg", "https://example.org/wiki/a", ORIGINAL, THUMB, 4000, "image/jpeg", "cc0", false, VUONG);
    assertThat(rejected(decide(page))).isEqualTo(RejectReason.HOST);
  }

  @Test
  void missingFileIsNotFound() {
    assertThat(rejected(PhotoDecision.decide(null, List.of(), PhotoCandidateSource.CURATED, 0, 20, PREFIXES)))
        .isEqualTo(RejectReason.NOT_FOUND);
  }

  // ---- TC-009: vị trí, giới hạn, chống trùng (maxPerPlace = 3 cho ca ngắn) ----

  static PhotoDecision place(List<ExistingPhoto> existing, PhotoCandidateSource source, Integer hint, int max) {
    return PhotoDecision.decide(good(), existing, source, hint, max, PREFIXES);
  }

  static ExistingPhoto at(int position) {
    return new ExistingPhoto(position, "https://commons.wikimedia.org/wiki/File:P" + position + ".jpg", false);
  }

  static ExistingPhoto removedAt(int position) {
    return new ExistingPhoto(position, "https://commons.wikimedia.org/wiki/File:R" + position + ".jpg", true);
  }

  @Test
  void positionsFollowRule15() {
    assertThat(accepted(place(List.of(), PhotoCandidateSource.CURATED, 0, 3)).position()).isZero();
    assertThat(accepted(place(List.of(), PhotoCandidateSource.OSM_TAG, null, 3)).position()).isEqualTo(10);
    assertThat(accepted(place(List.of(at(10)), PhotoCandidateSource.WIKIDATA_P18, null, 3)).position()).isEqualTo(11);
    assertThat(rejected(place(List.of(at(0), at(1), at(2)), PhotoCandidateSource.OSM_TAG, null, 3)))
        .isEqualTo(RejectReason.LIMIT);
    assertThat(accepted(place(List.of(at(0), at(1), at(2)), PhotoCandidateSource.CURATED, 0, 3)).position())
        .isEqualTo(3);
    assertThat(
            accepted(place(List.of(at(0), at(1), at(2), removedAt(3)), PhotoCandidateSource.CURATED, 1, 3)).position())
        .isEqualTo(4);
    assertThat(accepted(place(List.of(at(10), at(11)), PhotoCandidateSource.OSM_TAG, null, 3)).position())
        .isEqualTo(12);
    assertThat(rejected(place(List.of(at(10), at(11), at(12)), PhotoCandidateSource.OSM_TAG, null, 3)))
        .isEqualTo(RejectReason.LIMIT);
    assertThat(accepted(place(List.of(removedAt(0), at(10), at(11)), PhotoCandidateSource.OSM_TAG, null, 3)).position())
        .isEqualTo(12);
  }

  @Test
  void duplicatesAreRejected() {
    var same = new ExistingPhoto(10, PAGE, false);
    assertThat(rejected(place(List.of(same), PhotoCandidateSource.WIKIDATA_P18, null, 20)))
        .isEqualTo(RejectReason.DUPLICATE);
    var removed = new ExistingPhoto(10, PAGE, true);
    assertThat(rejected(place(List.of(removed), PhotoCandidateSource.CURATED, 0, 20)))
        .isEqualTo(RejectReason.DUPLICATE);
  }

  @Test
  void defaultLimitIsTwenty() {
    var nineteen = new java.util.ArrayList<ExistingPhoto>();
    for (int i = 10; i < 29; i++) nineteen.add(at(i));
    assertThat(accepted(place(nineteen, PhotoCandidateSource.COMMONS_CATEGORY, null, 20)).position()).isEqualTo(29);
    nineteen.add(at(29));
    assertThat(rejected(place(nineteen, PhotoCandidateSource.COMMONS_CATEGORY, null, 20))).isEqualTo(RejectReason.LIMIT);
  }
}
