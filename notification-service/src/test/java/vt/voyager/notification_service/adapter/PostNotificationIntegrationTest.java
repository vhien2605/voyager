package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import tools.jackson.databind.JsonNode;
import vt.voyager.notification_service.adapter.inbound.scheduler.CleanupJob;

/** TC-025 và phần chuông của TC-024, TC-026. */
class PostNotificationIntegrationTest extends PostEventTestSupport {
  private static final int ROUNDS = 50;
  private final Instant now = Instant.now();
  private final UUID postId = UUID.randomUUID();
  private Member owner;
  private Member an;
  private Member binh;

  @Autowired CleanupJob cleanup;

  @BeforeEach
  void members() {
    owner = member("Chủ bài");
    an = member("An");
    binh = member("Bình");
  }

  @Test
  void eachEventReachesItsRecipientsOnceWithTheFieldsOfItsKind() {
    UUID root = UUID.randomUUID();
    UUID answer = UUID.randomUUID();
    var events =
        List.of(
            reaction(postId, null, owner, an.id(), true, 1, now),
            reaction(postId, root, an, binh.id(), true, 1, now),
            commented(postId, root, null, an.id(), now, comment(owner)),
            commented(postId, answer, root, binh.id(), now.plusSeconds(1), comment(owner), reply(an)),
            mentioned(postId, null, owner.id(), now, binh),
            contentRemoved(binh, "COMMENT", now.minusSeconds(3600), now));
    var tripled = new ArrayList<Event>();
    events.forEach(it -> tripled.addAll(List.of(it, it, it)));

    happen(tripled.toArray(Event[]::new));

    var mine = byKind(owner);
    assertThat(mine.keySet()).containsExactlyInAnyOrder("POST_REACTION", "POST_COMMENT");
    assertLine(mine.get("POST_REACTION"), postId, null, "An");
    assertLine(mine.get("POST_COMMENT"), postId, answer, "An", "Bình");
    var theirs = byKind(an);
    assertThat(theirs.keySet()).containsExactlyInAnyOrder("COMMENT_REACTION", "COMMENT_REPLY");
    assertLine(theirs.get("COMMENT_REACTION"), postId, root, "Bình");
    assertLine(theirs.get("COMMENT_REPLY"), postId, answer, "Bình");
    var third = byKind(binh);
    assertThat(third.keySet()).containsExactlyInAnyOrder("MENTION", "CONTENT_REMOVED");
    assertLine(third.get("MENTION"), postId, null, "Chủ bài");
    var removed = third.get("CONTENT_REMOVED");
    assertThat(removed.get("people").size()).isZero();
    assertThat(removed.get("peopleCount").asInt()).isZero();
    assertThat(removed.get("contentKind").asString()).isEqualTo("COMMENT");
    assertThat(Instant.parse(removed.get("contentAt").asString()))
        .isCloseTo(now.minusSeconds(3600), org.assertj.core.api.Assertions.within(Duration.ofMillis(1)));
    assertThat(removed.get("postId").isNull()).isTrue();
    assertThat(removed.get("commentId").isNull()).isTrue();
    assertThat(unread(owner)).isEqualTo(2);
    assertThat(unread(binh)).isEqualTo(2);
  }

  @Test
  void nobodyIsToldAboutHisOwnActionAndOneActionGivesOneLine() {
    UUID root = UUID.randomUUID();
    happen(
        reaction(postId, null, owner, owner.id(), true, 1, now),
        commented(postId, root, null, owner.id(), now, comment(owner), mention(owner)),
        mentioned(postId, null, owner.id(), now, owner),
        commented(postId, UUID.randomUUID(), null, an.id(), now, comment(owner), mention(owner)));

    assertThat(byKind(owner).keySet()).containsExactly("MENTION");
    assertThat(unread(owner)).isEqualTo(1);
  }

  @Test
  void settingRemovingAndSettingAgainEndsTheSameInAllSixOrders() {
    int[][] orders = {{1, 2, 3}, {1, 3, 2}, {2, 1, 3}, {2, 3, 1}, {3, 1, 2}, {3, 2, 1}};
    for (int[] order : orders) {
      UUID kept = UUID.randomUUID();
      UUID gone = UUID.randomUUID();
      var mine = member("Chủ");
      for (int revision : order) {
        happen(reaction(kept, null, mine, an.id(), revision != 2, revision, now));
        happen(reaction(gone, null, mine, an.id(), revision == 2, revision, now));
      }

      assertThat(lines(mine))
          .as("thứ tự %d%d%d", order[0], order[1], order[2])
          .extracting(it -> it.get("postId").asString())
          .containsExactly(kept.toString());
    }
  }

  @Test
  void takingAReactionBackRemovesThePersonAlsoFromAReadLine() {
    happen(
        reaction(postId, null, owner, an.id(), true, 1, now),
        reaction(postId, null, owner, binh.id(), true, 1, now));
    long id = lines(owner).getFirst().get("id").asLong();
    read(owner, id);

    happen(reaction(postId, null, owner, an.id(), false, 2, now));
    assertThat(names(lines(owner).getFirst())).containsExactly("Bình");
    happen(reaction(postId, null, owner, binh.id(), false, 3, now));
    assertThat(lines(owner)).isEmpty();
  }

  @Test
  void aCommentDeletedBeforeItsCreationArrivesLeavesNothing() {
    UUID gone = UUID.randomUUID();
    happen(deleted(postId, now.plusSeconds(1), gone));
    happen(
        commented(postId, gone, null, an.id(), now, comment(owner), mention(binh)),
        mentioned(postId, gone, an.id(), now, binh),
        reaction(postId, gone, an, binh.id(), true, 1, now));

    assertThat(lines(owner)).isEmpty();
    assertThat(lines(binh)).isEmpty();
    assertThat(lines(an)).isEmpty();
  }

  @Test
  void aCommentDeletedWhileItsCreationIsBeingHandledLeavesNothing() throws Exception {
    UUID gone = UUID.randomUUID();
    int before = processed();
    try (Connection lock = holdBell(owner)) {
      publish(commented(postId, gone, null, an.id(), now, comment(owner)));
      await(() -> waitingForLock() >= 1);
      publish(deleted(postId, now.plusSeconds(1), gone));
      pause(700);
      lock.rollback();
    }
    await(() -> processed() == before + 2);

    assertThat(lines(owner)).isEmpty();
  }

  @Test
  void creatingAndDeletingProcessedTogetherNeverLeaveALine() {
    var owners = new ArrayList<Member>();
    var events = new ArrayList<Event>();
    for (int round = 0; round < ROUNDS; round++) {
      var post = UUID.randomUUID();
      var gone = UUID.randomUUID();
      var mine = member("Chủ " + round);
      owners.add(mine);
      events.add(commented(post, gone, null, an.id(), now, comment(mine)));
      events.add(deleted(post, now.plusSeconds(1), gone));
    }

    happen(events.toArray(Event[]::new));

    assertThat(jdbc.queryForObject("select count(*) from notifications", Integer.class)).isZero();
    assertThat(ready(POST_QUEUE + ".dlq")).isZero();
  }

  @Test
  void aPersonCountsOnceAndStaysWhileOneOfHisCommentsIsLeft() {
    var comments = new ArrayList<UUID>();
    for (int i = 0; i < 5; i++) {
      comments.add(UUID.randomUUID());
      happen(commented(postId, comments.get(i), null, an.id(), now.plusMillis(i), comment(owner)));
    }
    var line = lines(owner).getFirst();
    assertThat(line.get("peopleCount").asInt()).isEqualTo(1);
    assertThat(line.get("commentId").asString()).isEqualTo(comments.get(4).toString());

    happen(deleted(postId, now, comments.get(4)));
    line = lines(owner).getFirst();
    assertThat(line.get("peopleCount").asInt()).isEqualTo(1);
    assertThat(line.get("commentId").asString()).isEqualTo(comments.get(3).toString());

    happen(deleted(postId, now, comments.subList(0, 4).toArray(UUID[]::new)));
    assertThat(lines(owner)).isEmpty();
    assertThat(unread(owner)).isZero();
  }

  @Test
  void deletingACommentAlsoTakesItsReactionsAndReplies() {
    UUID root = UUID.randomUUID();
    UUID answer = UUID.randomUUID();
    happen(
        commented(postId, root, null, an.id(), now, comment(owner)),
        commented(postId, answer, root, binh.id(), now, comment(owner), reply(an)),
        reaction(postId, root, an, binh.id(), true, 1, now),
        reaction(postId, answer, binh, an.id(), true, 1, now),
        reaction(postId, null, owner, an.id(), true, 1, now));

    happen(deleted(postId, now, root, answer));

    assertThat(byKind(owner).keySet()).containsExactly("POST_REACTION");
    assertThat(lines(an)).isEmpty();
    assertThat(lines(binh)).isEmpty();
  }

  @Test
  void joiningKeepsTheIdAndRaisesThePosition() {
    happen(reaction(postId, null, owner, an.id(), true, 1, now));
    var first = lines(owner).getFirst();
    happen(reaction(UUID.randomUUID(), null, owner, an.id(), true, 1, now.plusSeconds(1)));

    happen(reaction(postId, null, owner, binh.id(), true, 1, now.plusSeconds(2)));

    var top = lines(owner).getFirst();
    assertThat(top.get("id")).isEqualTo(first.get("id"));
    assertThat(top.get("position").asLong()).isGreaterThan(lines(owner).get(1).get("position").asLong());
    assertThat(Instant.parse(top.get("createdAt").asString()))
        .isAfter(Instant.parse(first.get("createdAt").asString()));
    assertThat(names(top)).containsExactly("Bình", "An");
    assertThat(unread(owner)).isEqualTo(2);
    var page = bell(owner, "?size=1");
    assertThat(page.get("nextCursor").asLong()).isEqualTo(top.get("position").asLong());
    assertThat(items(bell(owner, "?size=1&cursor=" + page.get("nextCursor").asLong())))
        .extracting(it -> it.get("id").asLong())
        .containsExactly(lines(owner).get(1).get("id").asLong());
  }

  @Test
  void aClickReadsTheWholeLineAndTheNextPersonOpensANewOne() {
    happen(reaction(postId, null, owner, an.id(), true, 1, now));
    long id = lines(owner).getFirst().get("id").asLong();
    happen(reaction(postId, null, owner, binh.id(), true, 1, now));
    read(owner, id);
    assertThat(unread(owner)).isZero();

    happen(reaction(postId, null, owner, actor("Chi"), true, 1, now.plusSeconds(1)));

    assertThat(lines(owner)).extracting(it -> it.get("peopleCount").asInt()).containsExactly(1, 2);
    assertThat(unread(owner)).isEqualTo(1);
  }

  @Test
  void readingAllWithAnOldListDoesNotTouchALineJoinedSince() {
    happen(reaction(postId, null, owner, an.id(), true, 1, now));
    long seen = lines(owner).getFirst().get("position").asLong();
    happen(reaction(postId, null, owner, binh.id(), true, 1, now));

    readAll(owner, seen);

    assertThat(unread(owner)).isEqualTo(1);
    readAll(owner, lines(owner).getFirst().get("position").asLong());
    assertThat(unread(owner)).isZero();
  }

  @Test
  void readingWhileCommentsArriveLosesNobody() throws Exception {
    for (int round = 0; round < ROUNDS; round++) {
      var post = UUID.randomUUID();
      var mine = member("Chủ");
      happen(commented(post, UUID.randomUUID(), null, an.id(), now, comment(mine)));
      long id = lines(mine).getFirst().get("id").asLong();
      long seen = lines(mine).getFirst().get("position").asLong();

      together(
          List.<Callable<Object>>of(
              () -> {
                readAll(mine, seen);
                return null;
              },
              () -> {
                read(mine, id);
                return null;
              },
              () -> {
                happen(commented(post, UUID.randomUUID(), null, binh.id(), now, comment(mine)));
                return null;
              }));

      assertThat(lines(mine).stream().mapToInt(it -> it.get("peopleCount").asInt()).sum())
          .as("vòng " + round)
          .isEqualTo(2);
    }
  }

  @Test
  void blockingRemovesTheLinesBetweenTheTwoButNotTheRemovedContent() {
    UUID root = UUID.randomUUID();
    UUID mine = UUID.randomUUID();
    happen(
        reaction(postId, null, owner, an.id(), true, 1, now),
        commented(postId, root, null, binh.id(), now.minusSeconds(1), comment(owner)),
        commented(postId, mine, null, an.id(), now, comment(owner)),
        reaction(postId, mine, an, owner.id(), true, 1, now),
        contentRemoved(owner, "POST", now, now),
        contentRemoved(an, "POST", now, now));

    deliver(blocked(owner, an, now.plusSeconds(1)));

    var left = byKind(owner);
    assertThat(left.keySet()).containsExactlyInAnyOrder("POST_COMMENT", "CONTENT_REMOVED");
    assertThat(names(left.get("POST_COMMENT"))).containsExactly("Bình");
    assertThat(left.get("POST_COMMENT").get("commentId").asString()).isEqualTo(root.toString());
    assertThat(byKind(an).keySet()).containsExactly("CONTENT_REMOVED");
    assertThat(unread(owner)).isEqualTo(2);
    assertThat(unread(an)).isEqualTo(1);
  }

  @Test
  void eventsFromBeforeABlockOrAMinuteAfterItAreDroppedWhenTheyArriveLate() {
    deliver(blocked(owner, an, now));

    happen(
        reaction(postId, null, owner, an.id(), true, 1, now.minusSeconds(5)),
        commented(postId, UUID.randomUUID(), null, an.id(), now.plusSeconds(60), comment(owner)),
        mentioned(postId, null, owner.id(), now.plusSeconds(30), an));
    assertThat(lines(owner)).isEmpty();
    assertThat(lines(an)).isEmpty();

    happen(commented(postId, UUID.randomUUID(), null, an.id(), now.plusSeconds(61), comment(owner)));
    assertThat(byKind(owner).keySet()).containsExactly("POST_COMMENT");
  }

  @Test
  void aBlockThatArrivesAfterAnEventOfTheNextMinuteStillRemovesIt() {
    happen(commented(postId, UUID.randomUUID(), null, an.id(), now.plusSeconds(60), comment(owner)));
    happen(reaction(postId, null, owner, an.id(), true, 1, now.plusSeconds(61)));
    deliver(requested(UUID.randomUUID(), an, owner, now.plusSeconds(30)));

    deliver(blocked(owner, an, now));

    // Lời mời gửi lại sau khi bỏ chặn vẫn giữ như M16; cửa sổ 60 giây chỉ cho việc của bài.
    assertThat(byKind(owner).keySet())
        .containsExactlyInAnyOrder("POST_REACTION", "FRIEND_REQUEST");
  }

  @Test
  void blockingAndCommentingProcessedTogetherLeaveNoLine() {
    var events = new ArrayList<Event>();
    var blocks = new ArrayList<Event>();
    var owners = new ArrayList<Member>();
    for (int round = 0; round < ROUNDS; round++) {
      var mine = member("Chủ " + round);
      owners.add(mine);
      events.add(
          commented(UUID.randomUUID(), UUID.randomUUID(), null, an.id(), now.plusSeconds(1), comment(mine)));
      blocks.add(blocked(mine, an, now));
    }
    int before = processed();
    for (int i = 0; i < ROUNDS; i++) {
      publish(events.get(i));
      send(blocks.get(i));
    }

    await(() -> processed() == before + 2 * ROUNDS);

    assertThat(jdbc.queryForObject("select count(*) from notifications", Integer.class)).isZero();
  }

  @Test
  void aGroupHasOneUnreadLineByConstraint() {
    happen(reaction(postId, null, owner, an.id(), true, 1, now));

    assertThatThrownBy(
            () ->
                jdbc.update(
                    "insert into notifications (recipient_id, kind, source_key, created_at, group_key)"
                        + " select recipient_id, kind, 'khác', created_at, group_key from notifications"))
        .isInstanceOf(DuplicateKeyException.class);
  }

  @Test
  void theMarksAndDeletedCommentsAreKeptSevenDays() {
    for (int days : List.of(6, 8)) {
      jdbc.update(
          "insert into actor_marks values (?, ?, 1, now() - make_interval(days => ?))",
          "chỗ " + days,
          UUID.randomUUID(),
          days);
      jdbc.update(
          "insert into deleted_causes values (?, now() - make_interval(days => ?))",
          UUID.randomUUID(),
          days);
    }
    jdbc.update("delete from actor_marks where place not like 'chỗ %'");
    jdbc.update("delete from deleted_causes where deleted_at > now() - interval '1 day'");

    cleanup.run();

    assertThat(jdbc.queryForList("select place from actor_marks", String.class))
        .containsExactly("chỗ 6");
    assertThat(jdbc.queryForObject("select count(*) from deleted_causes", Integer.class))
        .isEqualTo(1);
  }

  @Test
  void theQueueHasTheSameRetryAndDeadLetterArrangementAsTheFriendQueue() {
    assertThat(
            (Object)
                rabbit.execute(
                    channel -> {
                      channel.queueDeclarePassive(POST_QUEUE);
                      channel.queueDeclare(
                          POST_QUEUE, true, false, false,
                          java.util.Map.of(
                              "x-dead-letter-exchange", "",
                              "x-dead-letter-routing-key", POST_QUEUE + ".dlq"));
                      channel.queueDeclare(
                          POST_QUEUE + ".retry", true, false, false,
                          java.util.Map.of(
                              "x-dead-letter-exchange", "",
                              "x-dead-letter-routing-key", POST_QUEUE));
                      return channel.queueDeclare(POST_QUEUE + ".dlq", true, false, false, null);
                    }))
        .isNotNull();
  }

  @Test
  void aBrokenEventGoesToTheDeadLetterQueue() {
    rabbit.execute(channel -> channel.queuePurge(POST_QUEUE + ".dlq"));
    var secret = "noi-dung-bi-mat";
    publishRaw("post.mentioned", secret);
    publish(commented(postId, UUID.randomUUID(), null, an.id(), now, new Notice(owner.id(), secret)));

    await(() -> ready(POST_QUEUE + ".dlq") == 2);
    happen(reaction(postId, null, owner, an.id(), true, 1, now));

    assertThat(lines(owner)).hasSize(1);
    rabbit.execute(channel -> channel.queuePurge(POST_QUEUE + ".dlq"));
  }

  @Test
  void anEventThatCannotBeSavedWaitsAndIsHandledLater() {
    jdbc.execute(
        "create function refuse_post_bell() returns trigger language plpgsql as $$ begin"
            + " if new.recipient_id = '" + owner.id()
            + "' then raise exception 'database ngung'; end if; return new; end $$");
    jdbc.execute(
        "create trigger refuse_post_bell before insert on notifications"
            + " for each row execute function refuse_post_bell()");
    int before = processed();
    try {
      publish(reaction(postId, null, owner, an.id(), true, 1, now));
      await(() -> ready(POST_QUEUE + ".retry") > 0);
    } finally {
      jdbc.execute("drop trigger refuse_post_bell on notifications");
      jdbc.execute("drop function refuse_post_bell()");
    }

    await(() -> processed() == before + 1);
    assertThat(lines(owner)).hasSize(1);
  }

  @Test
  void aNewLineIsPushedAtOnceAndJoinedLinesAtMostOnceASecond() {
    var tab = open(owner);
    happen(commented(postId, UUID.randomUUID(), null, an.id(), now, comment(owner)));
    await(() -> !tab.of("notification.created").isEmpty());
    var first = tab.of("notification.created").getFirst().get("data");
    assertThat(first.get("merged").asBoolean()).isFalse();

    long started = System.nanoTime();
    var last = UUID.randomUUID();
    for (int i = 0; i < 30; i++) {
      var id = i == 29 ? last : UUID.randomUUID();
      happen(commented(postId, id, null, actor("P" + i), now.plusMillis(i), comment(owner)));
      pause(50);
    }
    await(
        () ->
            tab.of("notification.created").getLast().get("data").get("peopleCount").asInt() == 31);
    long seconds = Duration.ofNanos(System.nanoTime() - started).toSeconds();
    pause(1500);

    var pushed = tab.of("notification.created").stream().map(it -> it.get("data")).toList();
    var joined = pushed.subList(1, pushed.size());
    assertThat(joined).allMatch(it -> it.get("merged").asBoolean());
    assertThat(joined.size()).isBetween(2, (int) seconds + 2);
    assertThat(pushed).extracting(it -> it.get("id").asLong()).containsOnly(first.get("id").asLong());
    assertThat(joined.getLast().get("commentId").asString()).isEqualTo(last.toString());
    assertThat(tab.unreadCounts()).containsOnly(1);
  }

  @Test
  void aHotPostSendsNoMoreThanTwoSignalsInAnySecond() {
    var tab = open(owner);
    var actors = IntStream.range(0, 40).mapToObj(i -> actor("H" + i)).toList();
    int before = processed();
    for (int i = 0; i < 40; i++) {
      publish(
          i % 2 == 0
              ? reaction(postId, null, owner, actors.get(i), true, 1, now.plusMillis(i))
              : commented(
                  postId, UUID.randomUUID(), null, actors.get(i), now.plusMillis(i), comment(owner)));
      pause(100);
    }
    long lastEvent = System.nanoTime();
    await(() -> processed() == before + 40);
    pause(3000);

    var pushed = tab.of("notification.created").stream().map(it -> it.get("data")).toList();
    var times = tab.createdTimes;
    long most =
        times.stream()
            .mapToLong(
                from -> times.stream().filter(it -> it >= from && it - from < 1_000_000_000L).count())
            .max()
            .orElse(0);
    var last = new HashMap<Long, Integer>();
    for (int i = 0; i < pushed.size(); i++) {
      last.put(pushed.get(i).get("id").asLong(), i);
    }
    long latest =
        last.values().stream()
            .mapToLong(i -> (times.get(i) - lastEvent) / 1_000_000)
            .max()
            .orElse(0);
    System.out.printf(
        "TC-035 nhỏ: %d tin, nhiều nhất %d trong 1 giây, tin cuối sau %d ms%n",
        pushed.size(), most, latest);

    assertThat(last).hasSize(2);
    assertThat(last.values())
        .allSatisfy(i -> assertThat(pushed.get(i).get("peopleCount").asInt()).isEqualTo(20));
    assertThat(latest).isLessThan(2000);
    assertThat(most).isLessThanOrEqualTo(2);
  }

  @Test
  void aJoinRightAfterALineIsCreatedStillArrives() {
    var tab = open(owner);
    happen(reaction(postId, null, owner, an.id(), true, 1, now));
    await(() -> tab.of("notification.created").size() == 1);
    long started = System.nanoTime();

    happen(reaction(postId, null, owner, binh.id(), true, 1, now));

    await(() -> tab.of("notification.created").size() == 2);
    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(2500));
    var joined = tab.of("notification.created").getLast().get("data");
    assertThat(joined.get("peopleCount").asInt()).isEqualTo(2);
    assertThat(joined.get("merged").asBoolean()).isTrue();
  }

  @Test
  void aFollowerJoiningKeepsTheIdAndIsNotMarkedMerged() {
    var tab = open(owner);
    deliver(followed(an, owner, now));
    await(() -> tab.of("notification.created").size() == 1);
    var first = tab.of("notification.created").getFirst().get("data");

    deliver(followed(binh, owner, now.plusSeconds(1)));
    await(() -> tab.of("notification.created").size() == 2);

    var second = tab.of("notification.created").getLast().get("data");
    assertThat(second.get("id")).isEqualTo(first.get("id"));
    assertThat(second.get("merged").asBoolean()).isFalse();
    assertThat(second.get("position").asLong()).isGreaterThan(first.get("position").asLong());
    assertThat(second.get("postId").isNull()).isTrue();
    assertThat(tab.of("notification.removed")).isEmpty();
  }

  @Test
  void aLineThatDisappearsIsTakenBackFromTheTab() {
    var comment = UUID.randomUUID();
    happen(commented(postId, comment, null, an.id(), now, comment(owner)));
    long id = lines(owner).getFirst().get("id").asLong();
    var tab = open(owner);

    happen(deleted(postId, now, comment));

    await(() -> !tab.unreadCounts().isEmpty());
    assertThat(tab.of("notification.removed").getFirst().get("data").get("id").asLong())
        .isEqualTo(id);
    assertThat(tab.unreadCounts()).containsExactly(0);
  }

  @Test
  void aThousandReactionsAndAThousandCommentsMakeExactlyTwoLines() {
    var events = new ArrayList<Event>();
    for (int i = 0; i < 1000; i++) {
      events.add(reaction(postId, null, owner, actor("R" + i), true, 1, now.plusMillis(i)));
      events.add(
          commented(postId, UUID.randomUUID(), null, actor("C" + i), now.plusMillis(i), comment(owner)));
    }
    int before = processed();
    long started = System.nanoTime();

    events.forEach(this::publish);
    awaitSlow(Duration.ofMinutes(5), () -> processed() == before + 2000);

    long handled = Duration.ofNanos(System.nanoTime() - started).toMillis();
    long asked = System.nanoTime();
    List<JsonNode> mine = lines(owner);
    System.out.printf(
        "TC-025: 2000 event trong %d ms, mở chuông %d ms%n",
        handled, Duration.ofNanos(System.nanoTime() - asked).toMillis());
    assertThat(mine).extracting(it -> it.get("peopleCount").asInt()).containsExactly(1000, 1000);
    assertThat(mine).extracting(it -> it.get("read").asBoolean()).containsOnly(false);
    assertThat(unread(owner)).isEqualTo(2);
    assertThat(names(byKind(owner).get("POST_REACTION"))).containsExactly("R999", "R998", "R997");
    assertThat(ready(POST_QUEUE + ".dlq")).isZero();
  }

  private static void assertLine(JsonNode line, UUID post, UUID comment, String... people) {
    assertThat(line.get("postId").asString()).isEqualTo(post.toString());
    if (comment == null) {
      assertThat(line.get("commentId").isNull()).isTrue();
    } else {
      assertThat(line.get("commentId").asString()).isEqualTo(comment.toString());
    }
    assertThat(names(line)).containsExactlyInAnyOrder(people);
    assertThat(line.get("peopleCount").asInt()).isEqualTo(people.length);
    assertThat(line.get("contentKind").isNull()).isTrue();
    assertThat(line.get("contentAt").isNull()).isTrue();
  }
}
