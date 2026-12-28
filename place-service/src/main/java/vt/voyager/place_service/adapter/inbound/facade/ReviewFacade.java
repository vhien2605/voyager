package vt.voyager.place_service.adapter.inbound.facade;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.AiChoiceRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.CreateReviewRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.EditReviewRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.MineResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.MyReviewResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PlaceRatingResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.ReviewPageResponse;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.ReviewResponse;
import vt.voyager.place_service.application.dto.ReviewForm;
import vt.voyager.place_service.application.dto.Viewer;
import vt.voyager.place_service.application.port.inbound.ReviewPhotoPort;
import vt.voyager.place_service.application.port.inbound.ReviewQueryInPort;
import vt.voyager.place_service.application.port.inbound.ReviewWritePort;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

/** Cửa vào application của phần đánh giá; giao dịch chỉ bọc bước ghi. */
@Component
@RequiredArgsConstructor
public class ReviewFacade {
  private final ReviewWritePort writes;
  private final ReviewQueryInPort queries;
  private final TransactionTemplate tx;
  private final ReviewPhotoPort photos;
  private final MediaLinks links;

  public record Posted(MyReviewResponse review, boolean created) {}

  public Posted create(UUID user, CreateReviewRequest r) {
    var form =
        new ReviewForm(
            r.scores(),
            r.comment(),
            r.tags(),
            r.visitedMonth(),
            r.photoIds(),
            r.aiAllowed(),
            r.aiNoticeVersion());
    var pending =
        writes.check(
            new UserId(user), new ReviewId(r.reviewId()), new PlaceId(r.placeId()), form);
    var saved = tx.execute(status -> writes.create(pending));
    return new Posted(own(saved.review()), saved.created());
  }

  public MyReviewResponse edit(UUID user, UUID reviewId, EditReviewRequest r) {
    var editor = new UserId(user);
    var id = new ReviewId(reviewId);
    var draft =
        writes.checkEdit(
            editor,
            id,
            new ReviewForm(
                r.scores(),
                r.comment(),
                r.tags(),
                r.visitedMonth(),
                r.photoIds(),
                r.aiAllowed(),
                r.aiNoticeVersion()));
    return own(tx.execute(status -> writes.edit(editor, id, r.version(), draft)));
  }

  public void chooseAi(UUID user, UUID reviewId, AiChoiceRequest r) {
    tx.executeWithoutResult(
        status ->
            writes.chooseAi(
                new UserId(user), new ReviewId(reviewId), r.aiAllowed(), r.aiNoticeVersion()));
  }

  public void delete(UUID user, UUID reviewId) {
    tx.executeWithoutResult(status -> writes.delete(new UserId(user), new ReviewId(reviewId)));
  }

  public MineResponse mine(UUID user, PlaceId placeId) {
    return new MineResponse(queries.mine(new UserId(user), placeId).map(this::own).orElse(null));
  }

  /** {@code user} là null khi đọc như khách. */
  public ReviewPageResponse list(
      PlaceId placeId, Map<String, String> params, UUID user, boolean moderator) {
    var viewer = user == null ? null : new Viewer(new UserId(user), moderator);
    var page = queries.list(ReviewListParams.parse(placeId, params), viewer);
    var shown = photos.shownOf(page.items().stream().map(it -> it.review().id()).toList());
    return new ReviewPageResponse(
        page.items().stream()
            .map(
                it ->
                    ReviewResponse.from(
                        it.review(),
                        it.author(),
                        viewer != null,
                        links.photos(shown.getOrDefault(it.review().id(), List.of()))))
            .toList(),
        page.next() == null ? null : page.next().encode());
  }

  /** Bản cho chính tác giả; hỏi tên và đọc ảnh sau khi giao dịch ghi đã commit. */
  private MyReviewResponse own(Review review) {
    return MyReviewResponse.from(
        review,
        queries.author(review.authorId()).orElse(null),
        links.photos(photos.of(review.id())));
  }

  public PlaceRatingResponse rating(PlaceId placeId) {
    var view = queries.rating(placeId);
    return new PlaceRatingResponse(
        view.average(),
        view.count(),
        view.criteria().stream()
            .map(c -> new PlaceRatingResponse.Criterion(c.code().name(), c.average()))
            .toList());
  }
}
