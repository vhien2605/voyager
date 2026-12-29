package vt.voyager.place_service.adapter.inbound.restful.dto.response;

import java.time.Instant;
import java.util.List;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.Person;

/** Kiểu {@code MyReview} của voyager-ui: chỉ trả cho chính tác giả. */
public record MyReviewResponse(
    String id,
    long version,
    Author author,
    List<Score> scores,
    String comment,
    List<String> tags,
    String visitedMonth,
    List<ReviewPhotoResponse> photos,
    int helpfulCount,
    Instant createdAt,
    Instant editedAt,
    boolean aiAllowed) {

  public record Author(String userId, String username, String displayName, String avatarUrl128) {

    /** Null khi chưa hỏi được tên. */
    static Author from(Person person) {
      return person == null
          ? null
          : new Author(
              person.userId().value().toString(),
              person.username(),
              person.displayName(),
              person.avatarUrl128());
    }
  }

  public record Score(String code, int stars) {

    static List<Score> of(Review review) {
      return review.scores().stars().entrySet().stream()
          .map(e -> new Score(e.getKey().name(), e.getValue()))
          .toList();
    }
  }

  public static MyReviewResponse from(
      Review review, Person author, List<ReviewPhotoResponse> photos) {
    var month = review.visitedMonth();
    return new MyReviewResponse(
        review.id().value().toString(),
        review.version(),
        Author.from(author),
        Score.of(review),
        review.comment().value(),
        review.tags().values().stream().map(Enum::name).toList(),
        month == null ? null : month.value().toString(),
        photos,
        review.helpfulCount(),
        review.createdAt(),
        review.editedAt(),
        review.aiChoice().allowed());
  }
}
