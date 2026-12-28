package vt.voyager.place_service.application.dto;

import java.util.List;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.PhotoId;

/** Đánh giá mới đã kiểm, chờ ghi cùng các ảnh theo thứ tự muốn hiện. */
public record PendingReview(Review review, List<PhotoId> photos) {}
