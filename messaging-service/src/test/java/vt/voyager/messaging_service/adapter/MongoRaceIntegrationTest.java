package vt.voyager.messaging_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vt.voyager.messaging_service.adapter.MongoFixture.people;
import static vt.voyager.messaging_service.adapter.MongoFixture.together;

import com.mongodb.MongoSocketException;
import com.mongodb.ServerAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import org.bson.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.test.util.ReflectionTestUtils;
import vt.voyager.messaging_service.adapter.inbound.facade.ConversationTurns;
import vt.voyager.messaging_service.application.dto.CreatedGroup;
import vt.voyager.messaging_service.application.dto.SentMessage;
import vt.voyager.messaging_service.domain.exception.GroupFullException;
import vt.voyager.messaging_service.domain.exception.InvalidFieldException;
import vt.voyager.messaging_service.domain.exception.NotFoundException;
import vt.voyager.messaging_service.domain.exception.VideoLimitException;

/**
 * TC-007 trên MongoDB thật. {@code instances} = 1 là một bản service, 2 là hai bản: hai hàng đợi
 * riêng, chỉ còn {@code lock()}, unique index và chạy lại giữ cho đúng.
 */
class MongoRaceIntegrationTest {
  private static final int ROUNDS = 20;

  private static AnnotationConfigApplicationContext context;
  private static MongoFixture it;

  @BeforeAll
  static void start() {
    context = MongoTestSupport.start("races");
    it = new MongoFixture(context);
  }

  @AfterAll
  static void stop() {
    context.close();
  }

  private static List<ConversationTurns> instances(int count) {
    return IntStream.range(0, count).mapToObj(i -> MongoFixture.turns(context)).toList();
  }

  private static ConversationTurns pick(List<ConversationTurns> turns, int i) {
    return turns.get(i % turns.size());
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2})
  void fiftySendersInOneGroup(int count) {
    var turns = instances(count);
    var people = people(50);
    var group = it.group(turns.getFirst(), people);
    var calls = new ArrayList<Callable<Object>>();
    for (int i = 0; i < 50; i++) {
      var sender = people.get(i);
      var mine = pick(turns, i);
      calls.add(() -> it.send(mine, sender, group, "tin"));
    }

    long start = System.nanoTime();
    var answers = together(calls);
    System.out.printf(
        "50 người gửi cùng lúc, %d bản service: %d ms%n",
        count, (System.nanoTime() - start) / 1_000_000);

    assertThat(answers).allMatch(a -> a instanceof SentMessage s && s.created());
    assertThat(it.seqs(group)).containsExactlyElementsOf(LongStream.rangeClosed(1, 51).boxed().toList());
    assertThat(((Number) it.one("conversations", group).get("lastSeq")).longValue()).isEqualTo(51);
    assertThat(it.events("chat.message.created", group.toString())).isEqualTo(51);
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2})
  void theSameClientMessageIdInParallel(int count) {
    var turns = instances(count);
    var people = people(2);
    var talk = it.direct(turns.getFirst(), people.get(0), people.get(1));
    var client = UUID.randomUUID();
    var calls = new ArrayList<Callable<Object>>();
    for (int i = 0; i < 20; i++) {
      var mine = pick(turns, i);
      calls.add(() -> it.send(mine, people.get(0), talk, client, "một lần", null, List.of()));
    }

    var answers = together(calls);

    assertThat(answers).allMatch(a -> a instanceof SentMessage s && s.message().seq() == 1);
    assertThat(answers).filteredOn(a -> ((SentMessage) a).created()).hasSize(1);
    assertThat(it.seqs(talk)).containsExactly(1L);
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2})
  void aPairOpensTheChatAtOnceAndAGroupRequestIsRepeated(int count) {
    var turns = instances(count);
    for (int round = 0; round < ROUNDS; round++) {
      var people = people(3);
      var calls = new ArrayList<Callable<Object>>();
      for (int i = 0; i < 6; i++) {
        var mine = pick(turns, i);
        int from = i % 2;
        calls.add(() -> it.direct(mine, people.get(from), people.get(1 - from)));
      }
      var answers = together(calls);
      assertThat(answers.stream().distinct()).hasSize(1).allMatch(UUID.class::isInstance);
      var talk = (UUID) answers.getFirst();
      assertThat(it.find("conversations", "members.userId", people.get(0))).hasSize(1);
      assertThat(it.find("read_states", "conversationId", talk)).hasSize(2);

      var request = UUID.randomUUID();
      var creations = new ArrayList<Callable<Object>>();
      for (int i = 0; i < 4; i++) {
        var mine = pick(turns, i);
        creations.add(
            () ->
                mine.call(
                    () ->
                        it.groups.create(
                            people.get(0), request, "Nhóm", people.subList(1, 3))));
      }
      var groups = together(creations);
      assertThat(groups).allMatch(CreatedGroup.class::isInstance);
      assertThat(groups.stream().map(g -> ((CreatedGroup) g).id()).distinct()).hasSize(1);
      assertThat(groups).filteredOn(g -> ((CreatedGroup) g).created()).hasSize(1);
      assertThat(it.seqs(((CreatedGroup) groups.getFirst()).id())).containsExactly(1L);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2})
  void twoAddsForTheLastPlace(int count) {
    var turns = instances(count);
    for (int round = 0; round < ROUNDS; round++) {
      var people = people(49);
      var group = it.group(turns.getFirst(), people);
      var newcomers = people(2);
      var calls = new ArrayList<Callable<Object>>();
      for (int i = 0; i < 2; i++) {
        var mine = pick(turns, i);
        var actor = people.get(i);
        var newcomer = newcomers.get(i);
        calls.add(
            () -> {
              mine.run(group, () -> it.groups.add(actor, group, List.of(newcomer)));
              return "added";
            });
      }

      var answers = together(calls);

      assertThat(answers).filteredOn("added"::equals).hasSize(1);
      assertThat(answers).filteredOn(GroupFullException.class::isInstance).hasSize(1);
      assertThat(it.one("conversations", group).getList("members", Document.class)).hasSize(50);
      assertThat(it.find("read_states", "conversationId", group)).hasSize(50);
      assertThat(it.seqs(group)).containsExactly(1L, 2L);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2})
  void sendAgainstRemoveAndRecall(int count) {
    var turns = instances(count);
    for (int round = 0; round < ROUNDS; round++) {
      var people = people(4);
      var admin = people.get(0);
      var removed = people.get(1);
      var author = people.get(2);
      var group = it.group(turns.getFirst(), people);
      it.send(turns.getFirst(), author, group, "bí mật");

      var answers =
          together(
              List.of(
                  () -> it.send(pick(turns, 0), removed, group, "trước khi bị xoá"),
                  () -> {
                    pick(turns, 1).run(group, () -> it.groups.remove(admin, group, removed));
                    return "removed";
                  },
                  () -> {
                    pick(turns, 0).run(group, () -> it.messages.recall(author, group, 2));
                    return "recalled";
                  },
                  () ->
                      it.send(
                          pick(turns, 1),
                          people.get(3),
                          group,
                          UUID.randomUUID(),
                          "trả lời",
                          2L,
                          List.of())));

      assertThat(answers.get(1)).isEqualTo("removed");
      assertThat(answers.get(2)).isEqualTo("recalled");
      assertThat(answers.get(3)).isInstanceOf(SentMessage.class);
      var seqs = it.seqs(group);
      assertThat(seqs).containsExactlyElementsOf(LongStream.rangeClosed(1, seqs.size()).boxed().toList());
      var lines =
          it.find("messages", "conversationId", group).stream()
              .filter(m -> m.getString("kind").equals("SYSTEM"))
              .mapToLong(m -> ((Number) m.get("seq")).longValue())
              .max()
              .orElseThrow();
      // Người bị xoá: gửi trước dòng xoá, hoặc không gửi được.
      if (answers.getFirst() instanceof SentMessage sent) {
        assertThat(sent.message().seq()).isLessThan(lines);
      } else {
        assertThat(answers.getFirst()).isInstanceOf(NotFoundException.class);
      }
      assertThat(it.find("read_states", "conversationId", group)).hasSize(3);
      var recalled =
          it.find("messages", "conversationId", group).stream()
              .filter(m -> ((Number) m.get("seq")).longValue() == 2)
              .findFirst()
              .orElseThrow();
      assertThat(recalled.get("content", Document.class)).doesNotContainKey("text");
      assertThat(recalled.getDate("changedAt")).isEqualTo(recalled.getDate("recalledAt"));
      assertThat(it.events("chat.message.changed", group.toString())).isEqualTo(1);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2})
  void oneFileInTwoMessages(int count) {
    var turns = instances(count);
    for (int round = 0; round < ROUNDS; round++) {
      var people = people(2);
      var talk = it.direct(turns.getFirst(), people.get(0), people.get(1));
      var file = it.upload(turns.getFirst(), people.get(0), talk, "IMAGE", 1).getFirst();
      // Cả hai qua bước kiểm trước khi bên nào ghi.
      var drafts =
          IntStream.range(0, 2)
              .mapToObj(
                  i ->
                      it.messages.check(
                          people.get(0), talk, UUID.randomUUID(), "", null, List.of(file), null))
              .toList();
      var calls = new ArrayList<Callable<Object>>();
      for (int i = 0; i < 2; i++) {
        var mine = pick(turns, i);
        var draft = drafts.get(i).draft();
        calls.add(() -> mine.call(talk, () -> it.messages.store(draft)));
      }

      var answers = together(calls);

      assertThat(answers).filteredOn(SentMessage.class::isInstance).hasSize(1);
      assertThat(answers).filteredOn(InvalidFieldException.class::isInstance).hasSize(1);
      assertThat(it.seqs(talk)).containsExactly(1L);
      assertThat(((Number) it.one("attachments", file).get("seq")).longValue()).isEqualTo(1);
      assertThat(it.events("media.attachment.image.requested", file.toString())).isEqualTo(1);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2})
  void resultAgainstRecallAgainstCleanUp(int count) {
    var turns = instances(count);
    for (int round = 0; round < ROUNDS; round++) {
      var people = people(2);
      var talk = it.direct(turns.getFirst(), people.get(0), people.get(1));
      var file = it.upload(turns.getFirst(), people.get(0), talk, "IMAGE", 1).getFirst();
      it.send(turns.getFirst(), people.get(0), talk, UUID.randomUUID(), "", null, List.of(file));
      // Như đã chờ 25 giờ mà chưa có kết quả.
      var longAgo = Date.from(Instant.now().minusSeconds(26 * 3600));
      it.mongo.updateFirst(
          new Query(Criteria.where("_id").is(file)),
          new Update().set("requestedAt", longAgo).set("processingStartedAt", longAgo),
          "attachments");
      var asset = UUID.randomUUID();
      var event = UUID.randomUUID();
      var first = pick(turns, 0);
      var second = pick(turns, 1);
      Callable<Object> ready =
          () -> {
            first.run(() -> it.attachments.ready(event, file, asset, 10, 10, null));
            return "ready";
          };

      var answers =
          together(
              List.of(
                  ready,
                  ready,
                  () -> {
                    second.run(talk, () -> it.messages.recall(people.get(0), talk, 1));
                    return "recalled";
                  },
                  () -> second.call(() -> it.attachments.cleanUp())));

      assertThat(answers).noneMatch(Exception.class::isInstance);
      assertThat(it.one("attachments", file)).isNull();
      assertThat(it.one("inbox", event)).isNotNull();
      // Đúng một lần xin xoá file vừa xử lý xong: không mồ côi, không xin hai lần.
      assertThat(it.events("media.delete.requested", asset.toString())).isEqualTo(1);
    }
  }

  @ParameterizedTest
  @ValueSource(ints = {1, 2})
  void twentyOneVideosInParallel(int count) {
    var turns = instances(count);
    var people = people(2);
    var talk = it.direct(turns.getFirst(), people.get(0), people.get(1));
    var calls = new ArrayList<Callable<Object>>();
    for (int i = 0; i < 21; i++) {
      var mine = pick(turns, i);
      calls.add(() -> it.upload(mine, people.get(0), talk, "VIDEO", 1));
    }

    var answers = together(calls);

    assertThat(answers).filteredOn(VideoLimitException.class::isInstance).hasSize(1);
    assertThat(answers).filteredOn(List.class::isInstance).hasSize(20);
    assertThat(it.one("video_quotas", people.get(0)).getList("uses", Document.class)).hasSize(20);
    assertThat(it.find("attachments", "ownerId", people.get(0))).hasSize(20);
  }

  @Test
  void onlyConflictsAreRerunAndNeverForMoreThanTwoSeconds() {
    var turns = MongoFixture.turns(context);
    var talk = UUID.randomUUID();
    var runs = new AtomicInteger();
    var down =
        new DataAccessResourceFailureException(
            "down", new MongoSocketException("down", new ServerAddress()));
    ((MongoSocketException) down.getCause()).addLabel("TransientTransactionError");

    assertThatThrownBy(
            () ->
                turns.run(
                    talk,
                    () -> {
                      runs.incrementAndGet();
                      throw down;
                    }))
        .isSameAs(down);
    assertThat(runs).hasValue(1);

    long start = System.nanoTime();
    assertThatThrownBy(
            () ->
                turns.run(
                    talk,
                    () -> {
                      runs.incrementAndGet();
                      throw new DuplicateKeyException("luôn trùng");
                    }))
        .isInstanceOf(CannotAcquireLockException.class);
    assertThat((System.nanoTime() - start) / 1_000_000).isBetween(1900L, 3000L);
    assertThat(runs.get()).isGreaterThan(2);

    // Chờ tới lượt quá 2 giây thì bỏ, việc không chạy.
    var waited =
        together(
            List.of(
                () -> {
                  turns.run(talk, () -> sleep(2500));
                  return "slow";
                },
                () -> {
                  sleep(100);
                  turns.run(talk, () -> runs.set(-1));
                  return "ran";
                }));
    assertThat(waited.get(0)).isEqualTo("slow");
    assertThat(waited.get(1)).isInstanceOf(CannotAcquireLockException.class);
    assertThat(runs.get()).isPositive();
    assertThat((java.util.Map<?, ?>) ReflectionTestUtils.getField(turns, "turns")).isEmpty();
  }

  private static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }
}
