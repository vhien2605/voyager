package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.ReactorCursor;

/** {@code counts} là số thật; {@code items} thiếu người đang chặn nhau và người bị khoá. */
public record ReactionPeople(ReactionCounts counts, List<Item> items, ReactorCursor next) {
  public record Item(Person person, ReactionKind kind) {}
}
