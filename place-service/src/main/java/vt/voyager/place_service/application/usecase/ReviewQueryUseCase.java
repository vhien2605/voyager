package vt.voyager.place_service.application.usecase;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import vt.voyager.place_service.application.dto.RatingView;
import vt.voyager.place_service.application.port.inbound.ReviewQueryInPort;
import vt.voyager.place_service.domain.aggregate.Place;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.exception.PlaceNotFoundException;
import vt.voyager.place_service.domain.repository.PlaceRatingRepository;
import vt.voyager.place_service.domain.repository.PlaceRepository;
import vt.voyager.place_service.domain.repository.ReviewRepository;
import vt.voyager.place_service.domain.value.CriteriaSet;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.UserId;

@RequiredArgsConstructor
public class ReviewQueryUseCase implements ReviewQueryInPort {
  private final PlaceRepository places;
  private final ReviewRepository reviews;
  private final PlaceRatingRepository ratings;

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
