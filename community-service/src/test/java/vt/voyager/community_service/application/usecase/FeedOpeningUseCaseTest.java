package vt.voyager.community_service.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vt.voyager.community_service.application.dto.FeedProfile;
import vt.voyager.community_service.application.dto.OwnSignals;
import vt.voyager.community_service.application.dto.RankedPosts;
import vt.voyager.community_service.application.port.outbound.FeedProfilePort;
import vt.voyager.community_service.application.port.outbound.FeedSignalsPort;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.application.port.outbound.RankedPostsStorePort;
import vt.voyager.community_service.application.port.outbound.SearchIndexPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.SearchUnavailableException;
import vt.voyager.community_service.domain.port.LockedUsersPort;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** TC-027: bảng tuổi của ADR-011 với đồng hồ đứng yên. */
class FeedOpeningUseCaseTest {
  private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");
  private static final FeedProfile BEACH = new FeedProfile(List.of("BEACH"), List.of(), true);

  private final FeedProfilePort profiles = mock();
  private final FeedSignalsPort signals = mock();
  private final SearchIndexPort index = mock();
  private final LockedUsersPort locked = mock();
  private final PostQueryPort posts = mock();
  private final PostAccessUseCase access = mock();
  private final RankedPostsStorePort store = mock();
  private final List<Runnable> jobs = new ArrayList<>();

  private final UserId me = new UserId(UUID.randomUUID());
  private final Viewer viewer = new Viewer(me, circle(), false);
  private final UUID old = UUID.randomUUID();
  private final UUID fresh = UUID.randomUUID();

  private final FeedOpeningUseCase opener =
      new FeedOpeningUseCase(
          profiles,
          signals,
          index,
          locked,
          posts,
          Clock.fixed(NOW, ZoneOffset.UTC),
          access,
          store,
          (user, work) -> jobs.add(work));

  private static vt.voyager.community_service.domain.value.Circle circle() {
    return new vt.voyager.community_service.domain.value.Circle(Set.of(), Set.of(), Set.of());
  }

  private static Post post(UUID id) {
    return Post.reconstitute(
        new PostId(id),
        new UserId(UUID.randomUUID()),
        UUID.randomUUID(),
        "bài",
        PostVisibility.PUBLIC,
        null,
        true,
        false,
        1,
        NOW,
        null,
        ReactionCounts.NONE,
        0,
        0,
        0,
        true,
        1);
  }

  private void kept(Duration age, FeedProfile under) {
    when(store.find(me))
        .thenReturn(
            Optional.of(
                new RankedPosts(List.of(old), NOW.minus(age), RankedPosts.markOf(under))));
  }

  @BeforeEach
  void world() {
    when(profiles.of(me)).thenReturn(Optional.of(BEACH));
    when(locked.locked()).thenReturn(Set.of());
    when(signals.mine(me)).thenReturn(OwnSignals.NONE);
    when(posts.findVisible(any(), anyCollection()))
        .thenReturn(List.of(post(old), post(fresh)));
    when(index.recommendations(any())).thenReturn(List.of(fresh));
    when(index.recommendationsIfFree(any())).thenReturn(List.of(fresh));
    when(access.viewer(any(), anyBoolean())).thenReturn(viewer);
  }

  private List<UUID> opened() {
    return opener.open(viewer).recommended();
  }

  @Test
  void anUnknownProfileOpensAsSwitchedOffAndLeavesTheKeptOrderAlone() {
    kept(Duration.ofSeconds(31), BEACH);
    assertThat(opened()).containsExactly(old);
    when(profiles.of(me)).thenReturn(Optional.empty());

    jobs.getFirst().run();
    var opening = opener.open(viewer);

    assertThat(opening.personalized()).isFalse();
    assertThat(opening.recommended()).containsExactly(fresh);
    verify(index, never()).recommendationsIfFree(any());
    verify(store, never()).save(any(), any());
  }

  private RankedPosts saved() {
    var captor = org.mockito.ArgumentCaptor.forClass(RankedPosts.class);
    verify(store).save(any(), captor.capture());
    return captor.getValue();
  }

  @ParameterizedTest
  @CsvSource({
    "PT10S, true, 0, true",
    "PT30S, true, 0, true",
    "PT31S, true, 1, true",
    "PT2M, true, 1, true",
    "PT2M1S, false, 0, true",
    "PT30M, false, 0, true",
    "PT30M1S, false, 0, false"
  })
  void eachAgeOfTheKeptOrder(Duration age, boolean reused, int background, boolean fallback) {
    kept(age, BEACH);

    assertThat(opened()).containsExactly(reused ? old : fresh);
    assertThat(jobs).hasSize(background);
    if (reused) {
      // Dùng lại thì không gom tín hiệu đắt và không hỏi.
      verify(signals, never()).mine(any());
      verify(signals, never()).friendPosts(any(), any());
      verifyNoInteractions(index);
    } else {
      assertThat(saved().ids()).containsExactly(fresh);
    }

    // Cùng tuổi đó mà không tính được.
    when(index.recommendations(any()))
        .thenThrow(new SearchUnavailableException(new IllegalStateException()));
    assertThat(opened()).isEqualTo(fallback ? List.of(old) : List.of());
  }

  @Test
  void anotherChoiceRanksAtOnceAndNeverFallsBackToTheOtherOne() {
    kept(Duration.ofSeconds(1), new FeedProfile(List.of("CAFE"), List.of(), true));
    assertThat(opened()).containsExactly(fresh);
    assertThat(saved().mark()).isEqualTo(RankedPosts.markOf(BEACH));

    when(index.recommendations(any()))
        .thenThrow(new SearchUnavailableException(new IllegalStateException()));
    assertThat(opened()).isEmpty();
  }

  @Test
  void theMarkFollowsTheSwitchInterestsAndStyles() {
    var mark = RankedPosts.markOf(BEACH);
    assertThat(mark).hasSize(RankedPosts.MARK_LENGTH);
    assertThat(RankedPosts.markOf(new FeedProfile(List.of("BEACH"), List.of(), false)))
        .isNotEqualTo(mark)
        .isEqualTo(RankedPosts.markOf(FeedProfile.OFF));
    assertThat(RankedPosts.markOf(new FeedProfile(List.of(), List.of("BEACH"), true)))
        .isNotEqualTo(mark);
  }

  @Test
  void aFailedRankingIsNotKeptAndARealEmptyOneIs() {
    when(store.find(me)).thenReturn(Optional.empty());
    when(index.recommendations(any()))
        .thenThrow(new SearchUnavailableException(new IllegalStateException()))
        .thenReturn(List.of());

    assertThat(opened()).isEmpty();
    verify(store, never()).save(any(), any());
    assertThat(opened()).isEmpty();
    assertThat(saved().ids()).isEmpty();
  }

  @Test
  void theBackgroundJobReadsEverythingWhenItRunsAndDoesNotWaitForAPlace() {
    kept(Duration.ofMinutes(1), BEACH);
    opened();
    // Đổi sở thích sau khi xếp việc: việc lưu dưới dấu của lúc chạy.
    var cafe = new FeedProfile(List.of("CAFE"), List.of(), true);
    when(profiles.of(me)).thenReturn(Optional.of(cafe));

    jobs.getFirst().run();

    verify(index).recommendationsIfFree(any());
    verify(index, never()).recommendations(any());
    assertThat(saved()).isEqualTo(new RankedPosts(List.of(fresh), NOW, RankedPosts.markOf(cafe)));
  }
}
