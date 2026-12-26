package vt.voyager.community_service.domain.value;

import java.util.UUID;

/**
 * Chỗ đang đọc của hai dòng bảng tin.
 *
 * @param opening lần mở; trống khi không chụp được, hai dòng chỉ còn theo giờ đăng
 * @param group nhóm đang đọc của dòng người quen (N2), sau bài {@code acquaintance}; trống là đầu nhóm
 * @param listed số mã đã đọc của danh sách đề xuất đã chụp
 * @param rest bài cuối đã đọc của phần nối sau danh sách; trống là chưa đọc
 */
public record FeedCursor(
    UUID opening,
    int group,
    PostPosition acquaintance,
    int listed,
    PostPosition rest,
    boolean acquaintanceTurn) {

  public static FeedCursor start(UUID opening) {
    return new FeedCursor(opening, 0, null, 0, null, true);
  }
}
