package vt.voyager.place_service.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import vt.voyager.place_service.application.dto.ReviewDraft;
import vt.voyager.place_service.application.dto.ReviewForm;
import vt.voyager.place_service.application.dto.SavedReview;
import vt.voyager.place_service.application.port.inbound.ReviewWritePort;
import vt.voyager.place_service.domain.aggregate.Contributor;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;
import vt.voyager.place_service.domain.exception.ReviewExistsException;
import vt.voyager.place_service.domain.exception.ReviewIdTakenException;
import vt.voyager.place_service.domain.exception.ReviewUnavailableException;
import vt.voyager.place_service.domain.exception.UploadMissingException;
import vt.voyager.place_service.domain.repository.ContributorRepository;
import vt.voyager.place_service.domain.repository.PlaceRatingRepository;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.repository.ReviewRepository;
import vt.voyager.place_service.domain.value.AiChoice;
import vt.voyager.place_service.domain.value.CriteriaSet;
import vt.voyager.place_service.domain.value.CriterionScores;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewComment;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.ReviewTags;
import vt.voyager.place_service.domain.value.UserId;
import vt.voyager.place_service.domain.value.VisitMonth;

/** Viết, sửa, xoá, đổi AI choice. Thứ tự khoá: Contributor, Review, rồi dòng điểm. */
@RequiredArgsConstructor
public class ReviewWriteUseCase implements ReviewWritePort {
  private final PlaceRepository places;
  private final ReviewRepository reviews;
  private final PlaceRatingRepository ratings;
  private final ContributorRepository contributors;
  private final Clock clock;

  @Override
  public Review check(UserId author, ReviewId id, PlaceId placeId, ReviewForm form) {
    Instant now = now();
    var draft = draft(placeId, form, now);
    return Review.write(
        id,
        placeId,
        author,
        draft.scores(),
        draft.comment(),
        draft.tags(),
        draft.visitedMonth(),
        draft.aiChoice(),
        now);
  }

  @Override
  public SavedReview create(Review review) {
    Contributor contributor = activeContributor(review.authorId());
    var sent = reviews.findById(review.id());
    if (sent.isPresent()) {
      if (!sent.get().authorId().equals(review.authorId())) {
        throw new ReviewIdTakenException();
      }
      return new SavedReview(sent.get(), false);
    }
    if (reviews.findByPlaceAndAuthor(review.placeId(), review.authorId()).isPresent()) {
      throw new ReviewExistsException();
    }
    contributor.send(review.createdAt());
    contributors.save(contributor);
    reviews.add(review);
    var rating = ratings.lock(review.placeId());
    rating.add(review.scores());
    ratings.save(rating);
    return new SavedReview(review, true);
  }

  @Override
  public ReviewDraft checkEdit(UserId editor, ReviewId id, ReviewForm form) {
    var review = reviews.findById(id).orElseThrow(ReviewUnavailableException::new);
    review.requireAuthor(editor);
    return draft(review.placeId(), form, now());
  }

  @Override
  public Review edit(UserId editor, ReviewId id, long seenVersion, ReviewDraft draft) {
    activeContributor(editor);
    var review = reviews.lock(id).orElseThrow(ReviewUnavailableException::new);
    var old = review.scores();
    review.edit(
        editor,
        seenVersion,
        draft.scores(),
        draft.comment(),
        draft.tags(),
        draft.visitedMonth(),
        now());
    review.chooseAi(editor, draft.aiChoice());
    reviews.save(review);
    var rating = ratings.lock(review.placeId());
    rating.replace(old, review.scores());
    ratings.save(rating);
    return review;
  }

  @Override
  public void chooseAi(UserId chooser, ReviewId id, Boolean allowed, Integer noticeVersion) {
    var choice = AiChoice.of(allowed, noticeVersion, now());
    activeContributor(chooser);
    var review = reviews.lock(id).orElseThrow(ReviewUnavailableException::new);
    review.chooseAi(chooser, choice);
    reviews.save(review);
  }

  @Override
  public void delete(UserId deleter, ReviewId id) {
    activeContributor(deleter);
    var review = reviews.lock(id).orElseThrow(ReviewUnavailableException::new);
    review.requireAuthor(deleter);
    reviews.delete(id);
    var rating = ratings.lock(review.placeId());
    rating.remove(review.scores());
    ratings.save(rating);
  }

  private Contributor activeContributor(UserId id) {
    var contributor = contributors.lock(id);
    contributor.requireActive();
    return contributor;
  }

  private ReviewDraft draft(PlaceId placeId, ReviewForm form, Instant now) {
    Place place = places.findById(placeId).orElseThrow(PlaceNotFoundException::new);
    var draft =
        new ReviewDraft(
            CriterionScores.of(CriteriaSet.of(place.categories()), form.scores()),
            new ReviewComment(form.comment()),
            ReviewTags.of(form.tags()),
            VisitMonth.parse(form.visitedMonth(), now),
            AiChoice.of(form.aiAllowed(), form.aiNoticeVersion(), now));
    // Chưa có nơi nhận ảnh: mọi mã ảnh đều là ảnh chưa tải lên.
    if (form.photoIds() != null && !form.photoIds().isEmpty()) {
      throw new UploadMissingException();
    }
    return draft;
  }

  /** PostgreSQL giữ tới micro giây; cắt sẵn để bản trả về giống bản đọc lại. */
  private Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.MILLIS);
  }
}
