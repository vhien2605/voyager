package vt.voyager.place_service.application.usecase;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.place_service.application.dto.AuthorReviewCriteria;
import vt.voyager.place_service.application.dto.AuthorReviews;
import vt.voyager.place_service.application.dto.RatingView;
import vt.voyager.place_service.application.dto.ReviewCriteria;
import vt.voyager.place_service.application.dto.ReviewPage;
import vt.voyager.place_service.application.dto.ReviewSlice;
import vt.voyager.place_service.application.dto.ReviewView;
import vt.voyager.place_service.application.dto.ReviewedPlace;
import vt.voyager.place_service.application.dto.Viewer;
import vt.voyager.place_service.application.port.inbound.ReviewQueryInPort;
import vt.voyager.place_service.application.port.outbound.AuthorReviewQueryPort;
import vt.voyager.place_service.application.port.outbound.ReviewQueryPort;
import vt.voyager.place_service.domain.aggregate.HelpfulVote;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;
import vt.voyager.place_service.domain.exception.ProfileUnavailableException;
import vt.voyager.place_service.domain.port.BlockedUsersPort;
import vt.voyager.place_service.domain.port.PhotoStorage;
import vt.voyager.place_service.domain.port.ProfileAccessPort;
import vt.voyager.place_service.domain.port.UserDirectoryPort;
import vt.voyager.place_service.domain.repository.HelpfulVoteRepository;
import vt.voyager.place_service.domain.repository.PlaceRatingRepository;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.repository.ReviewRepository;
import vt.voyager.place_service.domain.value.CriteriaSet;
import vt.voyager.place_service.domain.value.HelpfulChoice;
import vt.voyager.place_service.domain.value.Person;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

@RequiredArgsConstructor
public class ReviewQueryUseCase implements ReviewQueryInPort {
  private final PlaceRepository places;
  private final ReviewRepository reviews;
  private final PlaceRatingRepository ratings;
  private final ReviewQueryPort pages;
  private final BlockedUsersPort blocked;
  private final UserDirectoryPort people;
  private final HelpfulVoteRepository votes;
  private final ProfileAccessPort profiles;
  private final AuthorReviewQueryPort written;
  private final PhotoStorage storage;

  @Override
  public ReviewPage list(ReviewCriteria criteria, Viewer viewer) {
    place(criteria.placeId());
    var excluded = new HashSet<UserId>();
    if (viewer != null) {
      // Đánh giá của mình giao diện ghim riêng; kiểm duyệt viên thấy cả người chặn để gỡ (D16).
      excluded.add(viewer.id());
      if (!viewer.moderator()) {
        excluded.addAll(blocked.blockedWith(viewer.id()));
      }
    }
    return view(pages.page(criteria, excluded));
  }

  @Override
  public AuthorReviews listByAuthor(AuthorReviewCriteria criteria, UserId viewer) {
    if (!profiles.visible(viewer, criteria.authorId())) {
      throw new ProfileUnavailableException();
    }
    var page = view(written.page(criteria));
    var places =
        written.places(page.items().stream().map(it -> it.review().placeId()).toList());
    places.replaceAll(
        (id, place) ->
            place.thumbnailUrl() == null
                ? place
                : new ReviewedPlace(
                    id,
                    place.name(),
                    place.region(),
                    place.categories(),
                    storage.publicUrl(place.thumbnailUrl()).toString()));
    return new AuthorReviews(page, places);
  }

  @Override
  public Map<ReviewId, HelpfulChoice> votes(UserId viewer, Collection<ReviewId> reviews) {
    return votes.findByVoter(viewer, reviews).stream()
        .collect(Collectors.toMap(HelpfulVote::reviewId, HelpfulVote::choice));
  }

  private ReviewPage view(ReviewSlice slice) {
    var authors = people.find(slice.reviews().stream().map(Review::authorId).toList());
    return new ReviewPage(
        slice.reviews().stream()
            .map(it -> new ReviewView(it, authors.get(it.authorId())))
            .toList(),
        slice.next());
  }

  @Override
  public Optional<Person> author(UserId author) {
    return Optional.ofNullable(people.find(List.of(author)).get(author));
  }

  @Override
  public RatingView rating(PlaceId placeId) {
    var set = CriteriaSet.of(place(placeId).categories());
    var rating = ratings.find(placeId);
    return new RatingView(
        rating.average(),
        rating.count(),
        set.criteria().stream()
            .map(c -> new RatingView.CriterionAverage(c, rating.average(c)))
            .toList());
  }

  @Override
  public Optional<Review> mine(UserId author, PlaceId placeId) {
    place(placeId);
    return reviews.findByPlaceAndAuthor(placeId, author);
  }

  private Place place(PlaceId id) {
    return places.findById(id).orElseThrow(PlaceNotFoundException::new);
  }
}
