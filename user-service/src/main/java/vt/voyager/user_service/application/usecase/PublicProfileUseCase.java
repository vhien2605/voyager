package vt.voyager.user_service.application.usecase;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.user_service.domain.exception.SearchLimitException;
import vt.voyager.user_service.domain.port.SearchQuotaPort;
import vt.voyager.user_service.application.dto.PeoplePageResult;
import vt.voyager.user_service.application.dto.PublicProfileResult;
import vt.voyager.user_service.application.dto.SearchPeopleQuery;
import vt.voyager.user_service.application.port.inbound.PublicProfilePort;
import vt.voyager.user_service.application.port.outbound.CircleQueryPort;
import vt.voyager.user_service.application.port.outbound.PeopleIndexPort;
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
  private final CircleQueryPort circles;
  private final PeopleIndexPort index;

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
    String folded = people.fold(text);
    require(length(folded.strip()) >= MIN_TEXT, "q");
    require(query.page() >= 0, "page");
    require(query.size() >= 1 && query.size() <= MAX_SIZE, "size");
    quota
        .take(new UserId(query.viewer()), clock.instant())
        .ifPresent(
            retryAt -> {
              throw new SearchLimitException(retryAt);
            });
    var viewer = new UserId(query.viewer());
    String typed = text;
    long offset = (long) query.page() * query.size();
    var excluded = new ArrayList<>(circles.blockedEitherWay(viewer));
    excluded.add(viewer);
    // Lấy thừa một người để biết còn trang sau không.
    return index
        .search(folded, excluded, offset, query.size() + 1)
        .map(
            ids ->
                page(
                    inOrder(viewer, ids.stream().limit(query.size()).toList()),
                    ids.size() > query.size()))
        .orElseGet(
            () -> {
              var found = people.search(viewer, typed, offset, query.size() + 1);
              return page(
                  found.stream().limit(query.size()).toList(), found.size() > query.size());
            });
  }

  /** Đọc hồ sơ theo mã: chỉ mục chậm hơn database, nên khoá và chặn được xét lại ở đây. */
  private List<PublicProfile> inOrder(UserId viewer, List<UserId> ids) {
    var found =
        people.findAll(viewer, ids).stream()
            .collect(Collectors.toMap(PublicProfile::userId, Function.identity()));
    return ids.stream().map(found::get).filter(Objects::nonNull).toList();
  }

  private static PeoplePageResult page(List<PublicProfile> found, boolean hasNext) {
    return new PeoplePageResult(
        found.stream().map(PublicProfileResult::summary).toList(), hasNext);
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
