package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** TC-027 quyền và vòng đời của nhóm; phần nhóm của TC-016, TC-024 và TC-040. */
class GroupIntegrationTest extends GroupTestSupport {

  private static void assertRefused(HttpResponse<String> response, int status, String code) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
    assertThat(response.body()).contains("\"" + code + "\"");
  }

  private void assertInvalid(HttpResponse<String> response, String field) {
    assertRefused(response, 400, "VALIDATION_FAILED");
    assertThat(body(response).path("field").asString()).as(response.body()).isEqualTo(field);
  }

  private long groupsOf(Member creator) {
    return jdbc.queryForObject(
        "select count(*) from conversations where created_by = ?", Long.class, creator.id());
  }

  private JsonNode lastLine(Member me, String group) {
    var items = body(read(me, group, "?size=1")).path("items");
    return items.get(0);
  }

  private static void assertLine(
      JsonNode message, Member actor, String action, int count, Member... userIds) {
    assertThat(message.path("kind").asString()).isEqualTo("SYSTEM");
    assertThat(message.path("text").asString("?")).isEmpty();
    assertThat(message.path("senderId").asString()).isEqualTo(actor.id().toString());
    var system = message.path("system");
    assertThat(system.propertyNames())
        .containsExactlyInAnyOrder("action", "userIds", "count", "name", "newAdminId");
    assertThat(system.path("action").asString()).isEqualTo(action);
    assertThat(strings(system.path("userIds"))).containsExactly(names(userIds).toArray(String[]::new));
    assertThat(system.path("count").asInt(-1)).isEqualTo(count);
  }

  private static List<String> userIds(JsonNode people) {
    return people.valueStream().map(it -> it.path("userId").asString()).toList();
  }

  private JsonNode summary(Member me, String group) {
    var page = body(list(me, ""));
    return page.path("items")
        .valueStream()
        .filter(it -> it.path("id").asString().equals(group))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void theSizeOfTheGroupAndTheNameHaveLimits() {
    var a = member();
    var people = friendsOf(a, 50);

    for (var wrong :
        List.of(
            List.<UUID>of(),
            ids(people.subList(0, 1)),
            ids(people),
            ids(people.get(0), people.get(1), people.get(0)),
            ids(people.get(0), a))) {
      assertInvalid(createGroup(a, UUID.randomUUID(), "n", wrong), "memberIds");
    }
    var withNull = new ArrayList<>(ids(people.subList(0, 2)));
    withNull.add(null);
    assertInvalid(createGroup(a, UUID.randomUUID(), "n", withNull), "memberIds");
    assertInvalid(createGroup(a, UUID.randomUUID(), "n", null), "memberIds");
    var two = ids(people.subList(0, 2));
    // Surrogate lẻ phải gửi dạng escape: chữ thường sẽ bị đổi thành "?" trước khi tới server.
    assertInvalid(
        send(
            "POST",
            BASE + "/groups",
            a.token(),
            "{\"clientRequestId\":\"%s\",\"name\":\"a\\ud800\",\"memberIds\":[\"%s\",\"%s\"]}"
                .formatted(UUID.randomUUID(), two.get(0), two.get(1))),
        "name");
    for (var name :
        new String[] {null, "", "   ", "a".repeat(51), "a\nb", "a\u0000b", "\u200b\u200b"}) {
      assertInvalid(createGroup(a, UUID.randomUUID(), name, two), "name");
    }
    assertThat(groupsOf(a)).isZero();

    for (var name : List.of("a", "a".repeat(50), "😀".repeat(50))) {
      var response = createGroup(a, UUID.randomUUID(), "  " + name + " \n", two);
      assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
      assertThat(body(response).path("name").asString()).isEqualTo(name);
    }
    var full = createGroup(a, UUID.randomUUID(), "đông", ids(people.subList(0, 49)));
    assertThat(full.statusCode()).isEqualTo(201);
    assertThat(body(full).path("members")).hasSize(50);
  }

  @Test
  void aNewGroupHasItsMembersInOrderOneAdminAndOneLine() {
    var a = member();
    USERS.name(a.id(), "An");
    var others = friendsOf(a, 4);

    var response = createGroup(a, UUID.randomUUID(), "Đà Nẵng", ids(others));

    assertThat(response.statusCode()).isEqualTo(201);
    var group = body(response);
    var id = group.path("id").asString();
    assertThat(group.path("kind").asString()).isEqualTo("GROUP");
    assertThat(group.path("version").asLong(-1)).isZero();
    assertThat(group.path("lastSeq").asLong()).isEqualTo(1);
    assertThat(group.path("canSend").asBoolean()).isTrue();
    assertThat(group.path("blockedByMe").asBoolean(true)).isFalse();
    var expected = new ArrayList<>(List.of(a));
    expected.addAll(others);
    assertThat(userIds(group.path("members")))
        .containsExactlyElementsOf(expected.stream().map(it -> it.id().toString()).toList());
    assertThat(group.path("members").valueStream().map(it -> it.path("role").asString()))
        .containsExactly("ADMIN", "MEMBER", "MEMBER", "MEMBER", "MEMBER");
    assertThat(pointers(a, id)).containsExactly(1L, 1L);
    assertThat(unread(a)).isZero();
    var other = others.getFirst();
    assertThat(pointers(other, id)).containsExactly(0L, 0L);
    assertThat(unread(other)).isEqualTo(1);

    var first = lastLine(other, id);
    assertLine(first, a, "CREATED", 4, others.get(0), others.get(1), others.get(2));
    assertThat(first.path("system").path("name").asString()).isEqualTo("Đà Nẵng");
    assertThat(first.path("system").path("newAdminId").isNull()).isTrue();
    assertThat(lines(id)).isEqualTo(1);
    var page = body(read(other, id, ""));
    assertThat(userIds(page.path("people")))
        .containsExactlyInAnyOrderElementsOf(
            List.of(names(a, others.get(0), others.get(1), others.get(2)).toArray(String[]::new)));

    var list = body(list(others.get(1), ""));
    var item = list.path("items").get(0);
    assertThat(item.path("kind").asString()).isEqualTo("GROUP");
    assertThat(item.path("peer").isNull()).isTrue();
    assertThat(item.path("unread").asBoolean()).isTrue();
    assertThat(item.path("lastMessage").path("text").asString("?")).isEmpty();
    assertThat(item.path("lastMessage").path("system").path("name").asString())
        .isEqualTo("Đà Nẵng");
    assertThat(item.path("lastMessage").path("system").path("count").asInt()).isEqualTo(4);
    assertThat(userIds(list.path("people")))
        .containsExactlyInAnyOrder(names(a, others.get(0), others.get(1), others.get(2)).toArray(String[]::new));
    assertThat(list.path("people").valueStream().map(it -> it.path("displayName").asString()))
        .contains("An");

    await(() -> events.of(id).size() >= 2);
    pause(300);
    // Lượt đọc ở trên còn sinh tín hiệu Receipt, không thuộc phần này.
    var sent =
        events.of(id).stream()
            .filter(it -> !it.path("type").asString().equals("chat.receipts.changed"))
            .toList();
    assertThat(sent)
        .extracting(it -> it.path("type").asString())
        .containsExactlyInAnyOrder("chat.message.created", "chat.conversation.changed");
    for (var event : sent) {
      assertThat(strings(event.path("payload").path("recipientIds"))).hasSize(5);
      assertThat(event.toString()).doesNotContain("Đà Nẵng", "An");
    }
  }

  @Test
  void onlyMessageablePeopleCanStartAGroupAndNobodyIsCreatedOtherwise() {
    var a = member();
    var b = friendOf(a, "Bình");
    var c = friendOf(a, "Chi");
    var stranger = member();
    var locked = friendOf(a, "Khoá");
    USERS.lock(locked.id());

    var refused = createGroup(a, UUID.randomUUID(), "n", ids(b, stranger, c, locked));

    assertRefused(refused, 403, "NOT_MESSAGEABLE");
    assertThat(strings(body(refused).path("userIds")))
        .containsExactlyInAnyOrder(names(stranger, locked).toArray(String[]::new));
    assertThat(groupsOf(a)).isZero();
    USERS.down = true;
    // b và c vừa được trả lời "được" nên đã nhớ sẵn; người mới thì phải hỏi.
    var d = friendOf(a, "Dũng");
    assertRefused(
        createGroup(a, UUID.randomUUID(), "n", ids(b, d)), 503, "DEPENDENCY_UNAVAILABLE");
    assertThat(groupsOf(a)).isZero();
  }

  @Test
  void theSameRequestGivesTheSameGroupWhateverItSaysUntilILeft() {
    var a = member();
    var b = friendOf(a, "Bình");
    var c = friendOf(a, "Chi");
    var key = UUID.randomUUID();
    var first = createGroup(a, key, "một", ids(b, c));
    var id = body(first).path("id").asString();
    USERS.unfriend(a.id(), b.id());
    USERS.down = true;

    var again = createGroup(a, key, "khác hẳn", ids(member(), member()));

    assertThat(again.statusCode()).isEqualTo(200);
    assertThat(body(again).path("id").asString()).isEqualTo(id);
    assertThat(body(again).path("name").asString()).isEqualTo("một");
    assertThat(groupsOf(a)).isEqualTo(1);
    assertThat(lines(id)).isEqualTo(1);
    assertInvalid(createGroup(a, key, "", ids(b, c)), "name");
    // Khoá này của riêng người tạo.
    USERS.recover();
    var mine = createGroup(c, key, "của C", ids(friendOf(c, "x"), friendOf(c, "y")));
    assertThat(mine.statusCode()).isEqualTo(201);

    assertThat(leave(a, id).statusCode()).isEqualTo(204);
    var after = createGroup(a, key, "một", ids(b, c));
    assertRefused(after, 404, "NOT_FOUND");
    assertThat(after.body()).doesNotContain("một", b.id().toString());
  }

  @Test
  void aMemberAddsAFriendWhoReadsFromTheFirstMessageAndNobodySeesThemAsHavingRead() {
    var a = member();
    var b = friendOf(a, "Bình");
    var c = friendOf(a, "Chi");
    var e = friendOf(b, "Em");
    var id = newGroup(a, b, c);
    post(a, id, "trước khi có E");

    var response = add(b, id, e);

    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    assertThat(userIds(body(response).path("members"))).containsExactly(names(a, b, c, e).toArray(String[]::new));
    assertThat(body(response).path("version").asLong(-1)).isZero();
    assertThat(pointers(e, id)).containsExactly(0L, 0L);
    assertThat(pointers(b, id)).containsExactly(3L, 3L);
    assertThat(unread(e)).isEqualTo(1);
    assertThat(body(message(e, id, 2)).path("text").asString()).isEqualTo("trước khi có E");
    assertLine(lastLine(a, id), b, "ADDED", 1, e);
    assertThat(lastLine(a, id).path("system").path("name").isNull()).isTrue();
    assertThat(lines(id)).isEqualTo(2);
    assertThat(summary(a, id).path("unread").asBoolean()).isTrue();
    await(() -> events.of(id, "chat.conversation.changed").size() == 2);
    assertThat(strings(events.of(id, "chat.conversation.changed").getLast()
            .path("payload").path("recipientIds")))
        .containsExactlyInAnyOrder(names(a, b, c, e).toArray(String[]::new));
  }

  @Test
  void addingIsAllOrNobodyAndChecksInOrder() {
    var a = member();
    var b = friendOf(a, "Bình");
    var c = friendOf(a, "Chi");
    var d = friendOf(a, "Dũng");
    var id = newGroup(a, b, c);
    var stranger = member();

    assertInvalid(add(a, id, List.of()), "userIds");
    assertInvalid(add(a, id, (List<UUID>) null), "userIds");
    assertInvalid(add(a, id, d, d), "userIds");
    assertInvalid(add(a, id, IntStream.range(0, 50).mapToObj(i -> UUID.randomUUID()).toList()), "userIds");
    var already = add(a, id, d, b, a);
    assertRefused(already, 409, "ALREADY_MEMBER");
    assertThat(strings(body(already).path("userIds"))).containsExactlyInAnyOrder(names(b, a).toArray(String[]::new));
    var refused = add(a, id, d, stranger);
    assertRefused(refused, 403, "NOT_MESSAGEABLE");
    assertThat(strings(body(refused).path("userIds"))).containsExactly(stranger.id().toString());
    // Đầy được xét trước Messageable.
    var tooMany = new ArrayList<>(ids(friendsOf(a, 47)));
    tooMany.add(stranger.id());
    assertRefused(add(a, id, tooMany), 409, "GROUP_FULL");
    USERS.down = true;
    assertRefused(add(a, id, friendOf(a, "mới")), 503, "DEPENDENCY_UNAVAILABLE");
    assertThat(membersOf(id)).containsExactlyElementsOf(ids(a, b, c));
    assertThat(lines(id)).isEqualTo(1);
    USERS.recover();

    var rest = friendsOf(a, 47);
    assertThat(add(a, id, ids(rest)).statusCode()).isEqualTo(200);
    assertThat(membersOf(id)).hasSize(50);
    assertRefused(add(a, id, d), 409, "GROUP_FULL");
    var line = lastLine(a, id);
    assertLine(line, a, "ADDED", 47, rest.get(0), rest.get(1), rest.get(2));
  }

  @Test
  void onlyTheAdminRemovesOthersAndRenames() {
    var a = member();
    var b = friendOf(a, "Bình");
    var c = friendOf(a, "Chi");
    var id = newGroup(a, b, c);
    var client = UUID.randomUUID();
    assertThat(post(c, id, client, "của C").statusCode()).isEqualTo(201);

    assertRefused(remove(b, id, c), 403, "NOT_GROUP_ADMIN");
    assertRefused(rename(b, id, "của B", 0), 403, "NOT_GROUP_ADMIN");
    // Người không có trong nhóm: 404 trước khi xét quyền.
    assertRefused(remove(b, id, member()), 404, "NOT_FOUND");
    assertInvalid(rename(a, id, " ", 0), "name");
    assertRefused(rename(a, id, "mới", 7), 409, "VERSION_CONFLICT");

    var renamed = rename(a, id, "  Huế  ", 0);
    assertThat(renamed.statusCode()).as(renamed.body()).isEqualTo(200);
    assertThat(body(renamed).path("name").asString()).isEqualTo("Huế");
    assertThat(body(renamed).path("version").asLong()).isEqualTo(1);
    var line = lastLine(c, id);
    assertLine(line, a, "RENAMED", 0);
    assertThat(line.path("system").path("name").asString()).isEqualTo("Huế");
    long seq = line.path("seq").asLong();
    assertThat(rename(a, id, "Huế", 1).statusCode()).isEqualTo(200);
    assertThat(body(view(a, id)).path("lastSeq").asLong()).isEqualTo(seq);
    assertThat(body(view(a, id)).path("version").asLong()).isEqualTo(1);
    assertRefused(rename(a, id, "Huế", 0), 409, "VERSION_CONFLICT");

    assertThat(remove(a, id, c).statusCode()).isEqualTo(204);
    assertLine(lastLine(b, id), a, "REMOVED", 1, c);
    assertThat(body(view(b, id)).path("version").asLong()).isEqualTo(1);
    for (var response :
        List.of(
            view(c, id),
            read(c, id, ""),
            message(c, id, 2),
            post(c, id, client, "của C"),
            post(c, id, "nữa"),
            recall(c, id, 2),
            markRead(c, id, 1),
            mute(c, id, true),
            requestPictures(c, id, 1),
            gallery(c, id, ""),
            rename(c, id, "x", 1),
            add(c, id, a),
            leave(c, id),
            remove(c, id, b))) {
      assertRefused(response, 404, "NOT_FOUND");
      assertThat(response.body()).doesNotContain("của C", "Huế");
    }
    assertThat(body(list(c, "")).path("items")).isEmpty();
    assertThat(body(message(b, id, 2)).path("text").asString()).isEqualTo("của C");
    // Người đã rời vẫn có trong people, để viết được tên.
    assertThat(userIds(body(read(b, id, "")).path("people"))).contains(c.id().toString());
    await(() -> events.of(id, "chat.conversation.changed").size() == 3);
    assertThat(strings(events.of(id, "chat.conversation.changed").getLast()
            .path("payload").path("recipientIds")))
        .containsExactlyInAnyOrder(names(a, b, c).toArray(String[]::new));
    assertThat(strings(events.of(id, "chat.message.created").getLast()
            .path("payload").path("recipientIds")))
        .containsExactlyInAnyOrder(names(a, b).toArray(String[]::new));
  }

  @Test
  void theAdminWhoLeavesHandsOverToTheFirstWhoJoinedThenToTheOrderGiven() {
    var a = member();
    var b = friendOf(a, "Bình");
    var c = friendOf(a, "Chi");
    var d = friendOf(a, "Dũng");
    var id = newGroup(a, b, c);
    add(a, id, d);
    // Giờ không quyết định thứ tự.
    jdbc.update(
        "update conversation_members set joined_at = now() - interval '1 day'"
            + " where conversation_id = ?::uuid and user_id = ?",
        id,
        d.id());
    USERS.lock(a.id());
    assertThat(adminsOf(id)).containsExactly(a.id());
    USERS.recover();

    assertThat(leave(a, id).statusCode()).isEqualTo(204);

    assertThat(adminsOf(id)).containsExactly(b.id());
    var line = lastLine(c, id);
    assertLine(line, a, "LEFT", 0);
    assertThat(line.path("system").path("newAdminId").asString()).isEqualTo(b.id().toString());
    assertThat(userIds(body(read(c, id, "?size=1")).path("people")))
        .containsExactlyInAnyOrder(names(a, b).toArray(String[]::new));
    assertThat(unread(c)).isEqualTo(1);

    assertThat(leave(c, id).statusCode()).isEqualTo(204);
    assertThat(lastLine(b, id).path("system").path("newAdminId").isNull()).isTrue();
    assertThat(leave(b, id).statusCode()).isEqualTo(204);
    assertThat(adminsOf(id)).containsExactly(d.id());
    assertRefused(view(a, id), 404, "NOT_FOUND");
  }

  @Test
  void theLastOneWhoLeavesTakesTheGroupAndItsFilesAway() {
    var a = member();
    var b = friendOf(a, "Bình");
    var c = friendOf(a, "Chi");
    var id = newGroup(a, b, c);
    var files = uploaded(a, id, 3);
    var sent = sendFiles(a, id, null, files.subList(0, 3));
    assertThat(sent.statusCode()).as(sent.body()).isEqualTo(201);
    var done = UUID.randomUUID();
    ready(files.get(0), done);
    await(() -> "READY".equals(row(files.get(0)).get("status")));
    var unsent = asked(a, id, 2);
    reply(b, id, "trả lời", 2);
    var other = newGroup(a, b, c);
    var kept = asked(a, other, 1);
    assertThat(leave(b, id).statusCode()).isEqualTo(204);
    assertThat(leave(c, id).statusCode()).isEqualTo(204);
    awaitOutbox();
    long announced = events.of(id, "chat.message.created").size();

    assertThat(leave(a, id).statusCode()).isEqualTo(204);

    assertThat(count("messages", id)).isZero();
    assertThat(count("conversation_members", id)).isZero();
    assertThat(count("message_attachments", id)).isZero();
    assertThat(jdbc.queryForObject("select count(*) from conversations where id = ?::uuid", Long.class, id))
        .isZero();
    assertThat(row(unsent.getFirst())).isNull();
    assertThat(row(kept.getFirst())).isNotNull();
    assertThat(count("messages", other)).isEqualTo(1);
    awaitOutbox();
    assertThat(deletions(done)).isEqualTo(1);
    assertThat(media("media.delete.requested")).hasSize(1);
    // Không có System line cho người cuối.
    assertThat(events.of(id, "chat.message.created")).hasSize((int) announced);
    assertThat(strings(events.of(id, "chat.conversation.changed").getLast()
            .path("payload").path("recipientIds")))
        .containsExactly(a.id().toString());
    assertRefused(view(a, id), 404, "NOT_FOUND");

    // TC-024: kết quả tới sau khi nhóm đã xoá thì file vừa tạo bị xoá.
    var late = UUID.randomUUID();
    var lateEvent = UUID.randomUUID();
    ready(lateEvent, files.get(1), late);
    var failure = UUID.randomUUID();
    failed(failure, files.get(2), "INVALID_FILE");
    awaitHandled(lateEvent, failure);
    awaitOutbox();
    assertThat(deletions(late)).isEqualTo(1);
    assertThat(events.of(id, "chat.message.changed")).hasSize(1);
  }

  @Test
  void nothingElseTurnsIntoAGroupOperationOnADirectConversation() {
    var chat = chat();
    var c = friendOf(chat.a(), "Chi");

    for (var response :
        List.of(
            rename(chat.a(), chat.id(), "n", 0),
            add(chat.a(), chat.id(), c),
            leave(chat.a(), chat.id()),
            remove(chat.a(), chat.id(), chat.b()))) {
      assertRefused(response, 400, "VALIDATION_FAILED");
    }
    assertThat(count("conversation_members", chat.id())).isEqualTo(2);
    assertThat(count("messages", chat.id())).isZero();
  }

  @Test
  void aGroupSendsWithoutAskingAndASystemLineCannotBeQuotedOrRecalled() {
    var a = member();
    var b = friendOf(a, "Bình");
    var c = friendOf(a, "Chi");
    var id = newGroup(a, b, c);
    USERS.unfriend(a.id(), b.id());
    USERS.block(c.id(), b.id());

    assertThat(post(b, id, "vẫn gửi được").statusCode()).isEqualTo(201);
    assertThat(requestPictures(b, id, 1).statusCode()).isEqualTo(201);
    assertInvalid(reply(b, id, "trả lời", 1), "replyToSeq");
    assertRefused(recall(a, id, 1), 403, "NOT_MESSAGE_SENDER");
    // TC-016: Group admin không thu hồi được tin của người khác; người đã rời thì 404.
    assertRefused(recall(a, id, 2), 403, "NOT_MESSAGE_SENDER");
    assertThat(leave(c, id).statusCode()).isEqualTo(204);
    assertRefused(recall(c, id, 2), 404, "NOT_FOUND");
    assertThat(mute(b, id, true).statusCode()).isEqualTo(204);
    assertThat(recall(b, id, 2).statusCode()).isEqualTo(204);
    assertThat(body(view(b, id)).path("muted").asBoolean()).isTrue();
    assertThat(body(message(a, id, 2)).path("system").isNull()).isTrue();
  }

  @Test
  void systemLinesDoNotUseUpTheSixtyMessagesAMinute() {
    var a = member();
    var b = friendOf(a, "Bình");
    var c = friendOf(a, "Chi");
    var id = newGroup(a, b, c);
    for (int i = 0; i < 5; i++) {
      assertThat(rename(a, id, "tên " + i, i).statusCode()).isEqualTo(200);
    }
    CLOCK.advance(Duration.ofMillis(10));

    for (int i = 0; i < 60; i++) {
      assertThat(post(a, id, "tin " + i).statusCode()).isEqualTo(201);
    }
    assertRefused(post(a, id, "quá"), 429, "MESSAGE_LIMIT");
  }

  @Test
  void aPageCanNeedMorePeopleThanOneQuestionToUserServiceTakes() {
    var a = member();
    var b = friendOf(a, "Bình");
    var c = friendOf(a, "Chi");
    var id = newGroup(a, b, c);
    var strangers = new ArrayList<UUID>();
    for (int seq = 2; seq <= 50; seq++) {
      var subjects = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
      strangers.addAll(subjects);
      jdbc.update(
          "insert into messages (conversation_id, seq, sender_id, client_message_id, kind, body,"
              + " sent_at, action, subjects) values (?::uuid, ?, ?, gen_random_uuid(), 'SYSTEM',"
              + " '', now(), 'ADDED', string_to_array(?, ',')::uuid[])",
          id,
          seq,
          a.id(),
          String.join(",", subjects.stream().map(UUID::toString).toList()));
      USERS.name(subjects.getLast(), "Người " + seq);
    }
    jdbc.update("update conversations set last_seq = 50 where id = ?::uuid", id);

    var people = body(read(a, id, "")).path("people");

    assertThat(people.size()).isGreaterThan(140);
    assertThat(people.valueStream().map(it -> it.path("displayName").asString("")))
        .contains("Người 2", "Người 50");
  }
}
