package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.value.FeedCursor;

/** Một trang bảng tin. {@code emptyCircle}: chưa có bạn, chưa theo dõi ai. */
public record FeedPage(List<Item> items, FeedCursor next, boolean emptyCircle) {

  /** {@code followable}: người đăng hiện không phải người quen. */
  public record Item(PostView post, boolean followable) {}
}
