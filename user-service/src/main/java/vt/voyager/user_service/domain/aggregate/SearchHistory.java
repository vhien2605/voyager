package vt.voyager.user_service.domain.aggregate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.value.PlainText;
import vt.voyager.user_service.domain.value.UserId;

/** Lịch sử tìm của một User, mới nhất trước: tối đa 10 từ, không trùng sau khi bỏ dấu. */
public record SearchHistory(UserId userId, List<SearchEntry> entries)
    implements Aggregate<UserId> {
  private static final int MAX_ENTRIES = 10;
  private static final int MAX_TEXT = 100;

  public SearchHistory {
    entries = List.copyOf(entries);
  }

  /** Chữ người dùng gõ, đã cắt khoảng trắng hai đầu. Lỗi không mang theo chữ. */
  public static String clean(String text) {
    String cleaned = text == null ? "" : text.strip();
    if (cleaned.isEmpty()
        || cleaned.codePointCount(0, cleaned.length()) > MAX_TEXT
        || PlainText.hasNul(cleaned)
        // Nửa cặp surrogate đứng một mình hiện ra thành một code point trong vùng này.
        || cleaned.codePoints().anyMatch(it -> it >= 0xD800 && it <= 0xDFFF)) {
      throw new InvalidFieldException("text");
    }
    return cleaned;
  }

  /** Từ đã có thì giữ mã, lên đầu với cách viết mới. */
  public SearchHistory record(String text, String folded, Instant now) {
    UUID id =
        entries.stream()
            .filter(it -> it.folded().equals(folded))
            .map(SearchEntry::id)
            .findFirst()
            .orElseGet(UUID::randomUUID);
    return new SearchHistory(
        userId,
        Stream.concat(
                Stream.of(new SearchEntry(id, text, folded, now)),
                entries.stream().filter(it -> !it.id().equals(id)))
            .limit(MAX_ENTRIES)
            .toList());
  }

  @Override
  public UserId id() {
    return userId;
  }
}
