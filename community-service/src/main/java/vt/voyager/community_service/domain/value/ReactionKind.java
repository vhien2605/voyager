package vt.voyager.community_service.domain.value;

import java.util.Arrays;
import vt.voyager.community_service.domain.exception.InvalidFieldException;

public enum ReactionKind {
  LIKE,
  LOVE,
  HAHA,
  WOW,
  SAD,
  ANGRY;

  /** Đúng tên, phân biệt hoa thường; khác đi là 400. */
  public static ReactionKind parse(String name) {
    return Arrays.stream(values())
        .filter(it -> it.name().equals(name))
        .findFirst()
        .orElseThrow(() -> new InvalidFieldException("kind"));
  }
}
