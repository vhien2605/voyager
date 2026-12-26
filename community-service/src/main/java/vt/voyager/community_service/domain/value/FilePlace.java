package vt.voyager.community_service.domain.value;

import java.util.Objects;

/**
 * Chỗ một file của bài viết nằm. {@code comment} trống là file của chính bài; có thì là file của một
 * bình luận trong bài đó, nên nhận kết quả và xoá bài vẫn chỉ cần khoá dòng bài.
 */
public record FilePlace(PostId post, CommentId comment) {
  public FilePlace {
    Objects.requireNonNull(post);
  }
}
