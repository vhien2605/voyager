package vt.voyager.community_service.domain.value;

import java.util.ArrayList;
import java.util.List;

/**
 * Luật xen kẽ của bảng tin (N1): một bài người quen, một bài đề xuất; hết một bên thì bên kia lấp
 * vào. {@code acquaintanceTurn}: trang sau bắt đầu bằng bài người quen.
 */
public record FeedMix<T>(
    List<T> items, int fromAcquaintances, int fromRecommended, boolean acquaintanceTurn) {

  /** Lấy nhiều nhất {@code count} thứ từ đầu hai dòng. */
  public static <T> FeedMix<T> of(
      List<T> acquaintances, List<T> recommended, boolean acquaintanceTurn, int count) {
    var items = new ArrayList<T>();
    int first = 0;
    int second = 0;
    boolean turn = acquaintanceTurn;
    while (items.size() < count
        && (first < acquaintances.size() || second < recommended.size())) {
      boolean fromFirst =
          second >= recommended.size() || (turn && first < acquaintances.size());
      items.add(fromFirst ? acquaintances.get(first++) : recommended.get(second++));
      turn = !fromFirst;
    }
    return new FeedMix<>(items, first, second, turn);
  }
}
