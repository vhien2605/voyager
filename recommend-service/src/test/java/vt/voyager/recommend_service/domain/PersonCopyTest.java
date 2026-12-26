package vt.voyager.recommend_service.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.recommend_service.domain.aggregate.PersonCopy;

class PersonCopyTest {

  @Test
  void aCopyIsEitherThePersonAsTheSourceHasThemOrGone() {
    var id = UUID.randomUUID();

    var copy = PersonCopy.of(id, "do anh", "do_anh", true);
    var gone = PersonCopy.removed(id);

    assertThat(copy.id()).isEqualTo(id);
    assertThat(copy.nameKey()).isEqualTo("do anh");
    assertThat(copy.username()).isEqualTo("do_anh");
    assertThat(copy.locked()).isTrue();
    assertThat(copy.isRemoved()).isFalse();
    assertThat(gone.id()).isEqualTo(id);
    assertThat(gone.isRemoved()).isTrue();
  }
}
