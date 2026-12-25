package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.value.FeedCursor;
import vt.voyager.community_service.domain.value.FeedSection;

/** Một trang bảng tin, cả trang thuộc một phần. {@code emptyCircle}: chưa có bạn, chưa theo dõi ai. */
public record FeedPage(
    FeedSection section, List<PostView> items, FeedCursor next, boolean emptyCircle) {}
