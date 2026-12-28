package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.Person;

/** Kiểu {@code Review} của voyager-ui: không có số trung bình, số Không hay lựa chọn AI. */
public record ReviewResponse(
    String id,
    long version,
    MyReviewResponse.Author author,
    List<MyReviewResponse.Score> scores,
    String comment,
    List<String> tags,
    String visitedMonth,
    List<Object> photos,
    int helpfulCount,
    Instant createdAt,
    Instant editedAt,
    // Vắng hẳn với khách; thành viên chưa bấm thì là null.
    @JsonInclude(JsonInclude.Include.NON_NULL) Optional<String> myVote) {

  public static ReviewResponse from(Review review, Person author, boolean member) {
    var month = review.visitedMonth();
    return new ReviewResponse(
        review.id().value().toString(),
        review.version(),
        MyReviewResponse.Author.from(author),
        MyReviewResponse.Score.of(review),
        review.comment().value(),
        review.tags().values().stream().map(Enum::name).toList(),
        month == null ? null : month.value().toString(),
        // Ảnh của đánh giá sẽ điền ở đây khi có nơi lưu ảnh.
        List.of(),
        review.helpfulCount(),
        review.createdAt(),
        review.editedAt(),
        member ? Optional.empty() : null);
  }

  /** Cho người đã đăng nhập đã bấm; chưa bấm thì {@code choice} là null. */
  public ReviewResponse withMyVote(String choice) {
    return new ReviewResponse(
        id,
        version,
        author,
        scores,
        comment,
        tags,
        visitedMonth,
        photos,
        helpfulCount,
        createdAt,
        editedAt,
        Optional.ofNullable(choice));
  }
}
