package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.domain.exception.SearchLimitException;
import vt.voyager.user_service.domain.port.SearchQuotaPort;
import vt.voyager.user_service.application.dto.PeoplePageResult;
import vt.voyager.user_service.application.dto.PublicProfileResult;
import vt.voyager.user_service.application.dto.SearchPeopleQuery;
import vt.voyager.user_service.application.port.inbound.PublicProfilePort;
import vt.voyager.user_service.domain.exception.InvalidFieldException;
import vt.voyager.user_service.domain.exception.UserNotFoundException;
import vt.voyager.user_service.domain.repository.PreferenceRepository;
import vt.voyager.user_service.application.port.outbound.PublicProfileQueryPort;
import vt.voyager.user_service.domain.value.PlainText;
import vt.voyager.user_service.application.dto.PublicProfile;
import vt.voyager.user_service.domain.value.TravelPreference;
import vt.voyager.user_service.domain.value.UserId;

@RequiredArgsConstructor
public class PublicProfileUseCase implements PublicProfilePort {
  private static final int MIN_TEXT = 2;
  private static final int MAX_SIZE = 20;

  private final PublicProfileQueryPort people;
  private final PreferenceRepository preferences;
  private final SearchQuotaPort quota;
  private final Clock clock;

  @Override
  public PublicProfileResult view(UUID viewer, UUID target) {
    return show(people.findById(new UserId(viewer), new UserId(target)));
  }

  @Override
  public PublicProfileResult viewByUsername(UUID viewer, String username) {
    return show(people.findByUsername(new UserId(viewer), username.toLowerCase(Locale.ROOT)));
  }

  @Override
  public PeoplePageResult search(SearchPeopleQuery query) {
    String text = query.text() == null ? "" : query.text().strip();
    text = text.startsWith("@") ? text.substring(1).strip() : text;
    require(!PlainText.hasNul(text) && length(text) >= MIN_TEXT, "q");
    // Bỏ dấu có thể làm chuỗi ngắn lại, thậm chí rỗng và khớp mọi người.
    require(length(people.fold(text).strip()) >= MIN_TEXT, "q");
    require(query.page() >= 0, "page");
    require(query.size() >= 1 && query.size() <= MAX_SIZE, "size");
    quota
        .take(new UserId(query.viewer()), clock.instant())
        .ifPresent(
            retryAt -> {
              throw new SearchLimitException(retryAt);
            });
    // Lấy thừa một người để biết còn trang sau không.
    var found =
        people.search(
            new UserId(query.viewer()),
            text,
            (long) query.page() * query.size(),
            query.size() + 1);
    return new PeoplePageResult(
        found.stream().limit(query.size()).map(PublicProfileResult::summary).toList(),
        found.size() > query.size());
  }

  private static int length(String text) {
    return text.codePointCount(0, text.length());
  }

  private static void require(boolean valid, String field) {
    if (!valid) {
      throw new InvalidFieldException(field);
    }
  }

  private PublicProfileResult show(Optional<PublicProfile> found) {
    PublicProfile profile = found.orElseThrow(UserNotFoundException::new);
    return profile.detailsVisible()
        ? PublicProfileResult.full(
            profile, preferences.findById(profile.userId()).orElseGet(TravelPreference::empty))
        : PublicProfileResult.summary(profile);
  }
}
