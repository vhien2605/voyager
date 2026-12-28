package vt.voyager.place_service.application.port.inbound;

import java.util.Optional;
import vt.voyager.place_service.application.dto.RatingView;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.UserId;

public interface ReviewQueryInPort {
  RatingView rating(PlaceId placeId);

  Optional<Review> mine(UserId author, PlaceId placeId);
}
