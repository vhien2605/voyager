package vt.voyager.recommend_service.domain.value;

import java.util.List;

/** Chữ gốc và hashtag đã bỏ dấu của một bản bài; chỉ sống tới khi tách xong từ. */
public record PostText(String text, List<String> hashtags) {

  /** Chữ của bài không được vào log. */
  @Override
  public String toString() {
    return "PostText";
  }
}
