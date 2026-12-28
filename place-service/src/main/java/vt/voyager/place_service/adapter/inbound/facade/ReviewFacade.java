package vt.voyager.place_service.adapter.inbound.facade;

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
import vt.voyager.place_service.application.dto.ReviewForm;
import vt.voyager.place_service.application.port.inbound.ReviewQueryInPort;
import vt.voyager.place_service.application.port.inbound.ReviewWritePort;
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
    var review =
        writes.check(
            new UserId(user), new ReviewId(r.reviewId()), new PlaceId(r.placeId()), form);
    var saved = tx.execute(status -> writes.create(review));
    return new Posted(MyReviewResponse.from(saved.review()), saved.created());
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
    return MyReviewResponse.from(
        tx.execute(status -> writes.edit(editor, id, r.version(), draft)));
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
    return new MineResponse(
        queries.mine(new UserId(user), placeId).map(MyReviewResponse::from).orElse(null));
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
