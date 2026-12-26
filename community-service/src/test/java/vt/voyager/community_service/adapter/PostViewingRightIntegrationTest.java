package vt.voyager.community_service.adapter;

import vt.voyager.community_service.application.dto.FeedSlice;
import vt.voyager.community_service.application.usecase.MentionUseCase;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vt.voyager.community_service.domain.value.PostVisibility.FRIENDS;
import static vt.voyager.community_service.domain.value.PostVisibility.ONLY_ME;
import static vt.voyager.community_service.domain.value.PostVisibility.PUBLIC;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.application.port.outbound.ReactionQueryPort;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.application.usecase.PostAccessUseCase;
import vt.voyager.community_service.application.usecase.PostViewUseCase;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.application.port.outbound.FeedQueryPort;
import vt.voyager.community_service.domain.repository.PostQuotaRepository;
import vt.voyager.community_service.domain.value.Access;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * TC-003: bảng quyền xem viết tay từ P2, P21, P22, P23, P26, chạy qua luật ở domain và qua đường
 * danh sách (SQL trên PostgreSQL thật, rồi bỏ người đăng bị khoá).
 */
class PostViewingRightIntegrationTest extends PostTestSupport {

  private enum Who {
    SELF,
    FRIEND,
    FOLLOWER,
    FRIEND_AND_FOLLOWER,
    STRANGER,
    VIEWER_BLOCKS,
    AUTHOR_BLOCKS,
    BLOCKED_YET_LISTED_AS_FRIEND,
    MODERATOR_STRANGER,
    MODERATOR_BLOCKED
  }

  /**
   * Bài thường, người đăng không bị khoá. Mỗi ô ba chữ theo mức Công khai, Bạn bè, Chỉ mình tôi: F
   * xem và tương tác được, R chỉ đọc, - không. Cột: mở bằng link, qua danh sách, để bày tỏ và bình
   * luận.
   */
  private static final Map<Who, String[]> TABLE =
      Map.of(
          Who.SELF, new String[] {"FFF", "FFF", "FFF"},
          Who.FRIEND, new String[] {"FF-", "FF-", "FF-"},
          Who.FOLLOWER, new String[] {"F--", "F--", "F--"},
          Who.FRIEND_AND_FOLLOWER, new String[] {"FF-", "FF-", "FF-"},
          Who.STRANGER, new String[] {"F--", "F--", "F--"},
          Who.VIEWER_BLOCKS, new String[] {"---", "---", "---"},
          Who.AUTHOR_BLOCKS, new String[] {"---", "---", "---"},
          Who.BLOCKED_YET_LISTED_AS_FRIEND, new String[] {"---", "---", "---"},
          Who.MODERATOR_STRANGER, new String[] {"F--", "F--", "F--"},
          Who.MODERATOR_BLOCKED, new String[] {"R--", "---", "---"});

  private static final int BY_LINK = 0;
  private static final int IN_A_LIST = 1;
  private static final int TO_INTERACT = 2;

  /** Người đăng bị khoá hoặc bài hỏng: chỉ còn người đăng. */
  private static Access expected(
      Who who, PostVisibility visibility, boolean present, boolean broken, int path) {
    if (who != Who.SELF && (!present || broken)) {
      return Access.NONE;
    }
    return switch (TABLE.get(who)[path].charAt(visibility.ordinal())) {
      case 'F' -> Access.FULL;
      case 'R' -> Access.READ_ONLY;
      default -> Access.NONE;
    };
  }

  private static Viewer viewer(Who who, UserId author) {
    var me = who == Who.SELF ? author : new UserId(UUID.randomUUID());
    // Người khác trong Circle, để danh sách rỗng và danh sách không chứa người đăng đều được thử.
    var someone = new UserId(UUID.randomUUID());
    Set<UserId> friends =
        switch (who) {
          case FRIEND, FRIEND_AND_FOLLOWER, BLOCKED_YET_LISTED_AS_FRIEND -> Set.of(author, someone);
          default -> Set.of(someone);
        };
    Set<UserId> following =
        switch (who) {
          case FOLLOWER, FRIEND_AND_FOLLOWER -> Set.of(author);
          default -> Set.of();
        };
    Set<UserId> blocked =
        switch (who) {
          case VIEWER_BLOCKS, AUTHOR_BLOCKS, BLOCKED_YET_LISTED_AS_FRIEND, MODERATOR_BLOCKED ->
              Set.of(author);
          default -> Set.of();
        };
    return new Viewer(
        me,
        new Circle(friends, following, blocked),
        who == Who.MODERATOR_STRANGER || who == Who.MODERATOR_BLOCKED);
  }

  /** Ai cũng có tên trừ những người bị khoá. */
  private static UserDirectoryPort directoryWithout(Set<UserId> locked) {
    return new UserDirectoryPort() {
      @Override
      public Map<UserId, Person> find(Collection<UserId> users) {
        return require(users);
      }

      @Override
      public Map<UserId, Person> require(Collection<UserId> users) {
        var found = new HashMap<UserId, Person>();
        users.stream()
            .filter(it -> !locked.contains(it))
            .forEach(it -> found.put(it, new Person(it, "u", "Người", "/a", "/b")));
        return found;
      }
    };
  }

  @Test
  void theDomainRuleMatchesTheHandWrittenTable() {
    var wrong = new ArrayList<String>();
    var author = UUID.randomUUID();
    for (var who : Who.values()) {
      var viewer = viewer(who, new UserId(author));
      for (var visibility : PostVisibility.values()) {
        for (boolean broken : new boolean[] {false, true}) {
          var post = post(author, visibility, broken);
          for (boolean present : new boolean[] {true, false}) {
            var actual =
                List.of(
                    viewer.access(post, present, true),
                    viewer.access(post, present, false),
                    // Ghi lên bài cần FULL.
                    viewer.access(post, present, false) == Access.FULL ? Access.FULL : Access.NONE);
            for (int path : new int[] {BY_LINK, IN_A_LIST, TO_INTERACT}) {
              var expected = expected(who, visibility, present, broken, path);
              if (actual.get(path) != expected) {
                wrong.add(
                    "%s %s present=%s broken=%s path=%d: %s"
                        .formatted(who, visibility, present, broken, path, actual.get(path)));
              }
            }
          }
        }
      }
    }
    assertThat(wrong).isEmpty();
  }

  @Test
  void theListQueryMatchesTheSameTable() {
    var wrong = new ArrayList<String>();
    for (var who : Who.values()) {
      for (boolean present : new boolean[] {true, false}) {
        var author = UUID.randomUUID();
        var written = new ArrayList<Post>();
        for (var visibility : PostVisibility.values()) {
          for (boolean broken : new boolean[] {false, true}) {
            var post = post(author, visibility, broken);
            posts.add(post);
            written.add(post);
          }
        }
        var viewer = viewer(who, new UserId(author));
        var views =
            new PostViewUseCase(
                directoryWithout(present ? Set.of() : Set.of(new UserId(author))),
                query,
                new MentionUseCase(directoryWithout(Set.of())),
                reactions,
                publishings);
        var listed =
            views
                .of(viewer, query.findVisible(
                    viewer, written.stream().map(it -> it.id().value()).toList()))
                .stream()
                .map(it -> it.post().id())
                .collect(Collectors.toSet());
        for (var post : written) {
          boolean expected =
              expected(who, post.visibility(), present, post.broken(), IN_A_LIST) == Access.FULL;
          if (listed.contains(post.id()) != expected) {
            wrong.add(
                "%s %s present=%s broken=%s: listed=%s"
                    .formatted(who, post.visibility(), present, post.broken(), !expected));
          }
        }
      }
    }
    assertThat(wrong).isEmpty();
  }

  @Autowired FeedQueryPort lists;
  @Autowired vt.voyager.community_service.domain.repository.PublishingRepository publishings;

  /** Ba câu của bảng tin và trang cá nhân, từng câu một, theo cùng bảng. */
  @Test
  void theFeedQueriesMatchTheSameTable() {
    var wrong = new ArrayList<String>();
    for (var who : Who.values()) {
      var author = UUID.randomUUID();
      var written = new ArrayList<Post>();
      for (var visibility : PostVisibility.values()) {
        for (boolean broken : new boolean[] {false, true}) {
          var post = post(author, visibility, broken);
          posts.add(post);
          written.add(post);
        }
      }
      var viewer = viewer(who, new UserId(author));
      var known = viewer.acquaintances();
      var writer = Set.of(new UserId(author));
      // Người đăng ở trong số người quen hay không thì bài thuộc phần CIRCLE hay PUBLIC.
      boolean acquainted = known.contains(new UserId(author));
      var all = written.stream().map(it -> it.id().value()).collect(Collectors.toSet());
      var queries =
          Map.of(
              "bước 1",
              lists.amongNewest(viewer, acquainted ? known : writer, FeedSlice.ALL, null, 6),
              "bước 2",
              lists.byAuthors(viewer, acquainted ? known : writer, FeedSlice.ALL, null, 50),
              "theo mã",
              lists.byIds(viewer, writer, all, FeedSlice.ALL, null, 50),
              "trang cá nhân",
              lists.byAuthors(viewer, writer, FeedSlice.ALL, null, 50),
              "người khác",
              lists.fromOthers(
                  viewer, acquainted ? Set.of(viewer.user()) : known, FeedSlice.ALL, null, 50));
      for (var query : queries.entrySet()) {
        var listed = query.getValue().stream().map(Post::id).collect(Collectors.toSet());
        for (var post : written) {
          boolean expected =
              expected(who, post.visibility(), true, post.broken(), IN_A_LIST) == Access.FULL
                  // Phần PUBLIC không có bài của chính mình.
                  && !(who == Who.SELF && query.getKey().equals("người khác"));
          if (listed.contains(post.id()) != expected) {
            wrong.add(
                "%s %s %s broken=%s: listed=%s"
                    .formatted(
                        query.getKey(), who, post.visibility(), post.broken(), !expected));
          }
        }
      }
    }
    assertThat(wrong).isEmpty();
  }

  @Autowired TransactionTemplate transactions;
  @Autowired ReactionQueryPort reactions;
  @Autowired PostQueryPort query;
  @Autowired PostQuotaRepository quotas;

  private PostAccessUseCase gate(Set<UserId> locked) {
    // Cửa không tự hỏi Circle khi đã được đưa Viewer.
    return new PostAccessUseCase(posts, null, directoryWithout(locked));
  }

  /** Cửa dùng cho các thao tác: đọc, ghi trước giao dịch, và khoá dòng trong giao dịch. */
  @Test
  void theGateRefusesEverythingItDoesNotAllowWithOneError() {
    var author = named("An");
    var publicPost = post(author.id(), PUBLIC, false);
    var friendsPost = post(author.id(), FRIENDS, false);
    var mine = post(author.id(), ONLY_ME, false);
    List.of(publicPost, friendsPost, mine).forEach(posts::add);
    var writer = new UserId(author.id());
    var gate = gate(Set.of());
    var stranger = viewer(Who.STRANGER, writer);
    var moderator = viewer(Who.MODERATOR_BLOCKED, writer);

    assertThat(gate.requireReadable(stranger, publicPost.id().value())).isEqualTo(publicPost);
    assertThat(gate.requireFull(stranger, publicPost.id().value())).isEqualTo(publicPost);
    assertThat(gate.requireReadable(moderator, publicPost.id().value())).isEqualTo(publicPost);
    Post lockedRow = transactions.execute(s -> gate.lock(stranger, publicPost.id().value()));
    assertThat(lockedRow).isEqualTo(publicPost);
    for (var refused :
        List.<Runnable>of(
            () -> gate.requireReadable(stranger, friendsPost.id().value()),
            () -> gate.requireReadable(stranger, UUID.randomUUID()),
            () -> gate.requireFull(moderator, publicPost.id().value()),
            () -> gate.requireFull(stranger, mine.id().value()),
            () -> gate(Set.of(writer)).requireReadable(stranger, publicPost.id().value()),
            () -> gate(Set.of(writer)).requireFull(stranger, publicPost.id().value()),
            () -> transactions.execute(s -> gate.lock(stranger, friendsPost.id().value())),
            () -> transactions.execute(s -> gate.lock(moderator, publicPost.id().value())),
            () -> transactions.execute(s -> gate.lock(stranger, UUID.randomUUID())))) {
      assertThatThrownBy(refused::run).isInstanceOf(PostUnavailableException.class);
    }
    // Người đăng luôn vào được bài của mình, không cần hỏi tên.
    var self = viewer(Who.SELF, writer);
    assertThat(gate(Set.of(writer)).requireFull(self, mine.id().value())).isEqualTo(mine);
  }

  @Test
  void aStoredPostReadsBackUnchanged() {
    var post = post(UUID.randomUUID(), FRIENDS, true);
    posts.add(post);

    // equals chỉ so định danh, nên so từng trường.
    assertThat(posts.find(post.id())).get().usingRecursiveComparison().isEqualTo(post);
    assertThat(posts.find(new PostId(UUID.randomUUID()))).isEmpty();
  }

  /** Hai đường ghi tách nhau: bày tỏ không ghi đè chữ, sửa chữ không ghi đè số đếm. */
  @Test
  void theTextAndTheCountsAreWrittenApart() {
    var post = post(UUID.randomUUID(), PUBLIC, false);
    posts.add(post);
    var changed =
        Post.reconstitute(
            post.id(),
            post.authorId(),
            post.clientPostId(),
            "chữ mới",
            FRIENDS,
            null,
            false,
            true,
            2,
            post.createdAt(),
            post.createdAt(),
            new ReactionCounts(Map.of(ReactionKind.LIKE, 1, ReactionKind.ANGRY, 6)),
            7,
            8,
            9, true, 1);

    posts.save(changed);
    assertThat(posts.find(post.id()))
        .get()
        .usingRecursiveComparison()
        .ignoringFields("reactions", "commentCount", "shareCount", "revision")
        .isEqualTo(changed);
    assertThat(posts.find(post.id()).orElseThrow().revision()).isZero();
    assertThat(posts.find(post.id()).orElseThrow().commentCount()).isZero();

    posts.save(post);
    posts.saveCounts(changed);
    var counted = posts.find(post.id()).orElseThrow();
    assertThat(counted.text()).isEqualTo(post.text());
    assertThat(counted.version()).isEqualTo(1);
    assertThat(counted.reactions()).isEqualTo(changed.reactions());
    assertThat(counted.commentCount()).isEqualTo(7);
    assertThat(counted.shareCount()).isEqualTo(8);
    assertThat(counted.revision()).isEqualTo(9);
  }

  @Test
  void listsAreNewestFirst() {
    var author = UUID.randomUUID();
    var older = post(author, PUBLIC, false);
    pause(5);
    var newer = post(author, PUBLIC, false);
    posts.add(older);
    posts.add(newer);
    var viewer = viewer(Who.STRANGER, new UserId(author));

    assertThat(query.findVisible(viewer, List.of(older.id().value(), newer.id().value())))
        .containsExactly(newer, older);
  }

  @Test
  void theRowAndTheAuthorStayLockedUntilTheTransactionEnds() {
    var post = post(UUID.randomUUID(), PUBLIC, false);
    posts.add(post);
    var author = post.authorId();

    transactions.executeWithoutResult(
        outer -> {
          assertThat(posts.lock(post.id())).contains(post);
          quotas.lock(author);
          // Kết nối khác phải chờ, quá 2 giây thì bỏ.
          assertThat(elsewhere(() -> posts.lock(post.id())))
              .hasMessageContaining("lock timeout");
          assertThat(elsewhere(() -> quotas.lock(author)))
              .hasMessageContaining("lock timeout");
          assertThat(elsewhere(() -> quotas.lock(new UserId(UUID.randomUUID())))).isNull();
        });
    assertThat(elsewhere(() -> posts.lock(post.id()))).isNull();
  }

  /** Chạy trong một giao dịch ở luồng khác; trả lỗi nếu có. */
  private Throwable elsewhere(Runnable work) {
    try {
      return java.util.concurrent.CompletableFuture.supplyAsync(
              () -> {
                try {
                  transactions.executeWithoutResult(s -> work.run());
                  return null;
                } catch (RuntimeException e) {
                  return (Throwable) e;
                }
              })
          .get();
    } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
      throw new IllegalStateException(e);
    }
  }
}
