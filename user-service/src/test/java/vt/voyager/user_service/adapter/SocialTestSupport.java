package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Gọi API quan hệ và đọc thẳng kết quả trong database. Các lớp con dùng chung một context. */
abstract class SocialTestSupport extends ApiTestSupport {
  @ServiceConnection(name = "redis")
  static final GenericContainer<?> REDIS =
      new GenericContainer<>("redis:7.4.11-alpine").withExposedPorts(6379);

  static {
    REDIS.start();
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired JsonMapper json;

  record Member(UUID id, String token) {}

  static Callable<HttpResponse<String>> task(Callable<HttpResponse<String>> task) {
    return task;
  }

  Member member() {
    UUID id = UUID.randomUUID();
    var member = new Member(id, token(id, KEY, List.of("USER"), 300));
    call("GET", "/api/users/me", member.token());
    return member;
  }

  HttpResponse<String> invite(Member from, Member to) {
    return send(
        "POST",
        "/api/users/me/friend-requests",
        from.token(),
        "{\"userId\":\"" + to.id() + "\"}");
  }

  HttpResponse<String> accept(Member me, Member sender) {
    return call(
        "POST", "/api/users/me/friend-requests/" + sender.id() + "/accept", me.token());
  }

  HttpResponse<String> remove(Member me, Member other) {
    return call("DELETE", "/api/users/me/friend-requests/" + other.id(), me.token());
  }

  HttpResponse<String> unfriend(Member me, Member other) {
    return call("DELETE", "/api/users/me/friends/" + other.id(), me.token());
  }

  HttpResponse<String> view(Member viewer, Member target) {
    return call("GET", "/api/users/" + target.id(), viewer.token());
  }

  JsonNode requests(Member me, String query) {
    return read(call("GET", "/api/users/me/friend-requests?direction=" + query, me.token()));
  }

  String relationship(Member viewer, Member target) {
    return relationshipIn(view(viewer, target));
  }

  String relationshipIn(HttpResponse<String> response) {
    return read(response).get("relationship").asString();
  }

  JsonNode read(HttpResponse<String> response) {
    assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    return json.readTree(response.body());
  }

  List<String> events() {
    return new ArrayList<>(
        jdbc.queryForList(
            "select type from outbox_events where type like 'social.%' order by created_at",
            String.class));
  }

  int sent(Member member) {
    return jdbc.queryForObject(
        "select count(*) from friend_request_log where sender_id = ?", Integer.class, member.id());
  }

  int follows(Member one, Member two) {
    return jdbc.queryForObject(
        "select count(*) from user_follows"
            + " where follower_id in (?, ?) and followee_id in (?, ?)",
        Integer.class,
        one.id(), two.id(), one.id(), two.id());
  }

  void alreadySent(Member member, int count, Instant at) {
    jdbc.update(
        "insert into friend_request_log (sender_id, sent_at)"
            + " select ?, ?::timestamptz from generate_series(1, ?)",
        member.id(), at.toString(), count);
  }

  HttpResponse<String> follow(Member me, Member other) {
    return call("PUT", "/api/users/me/following/" + other.id(), me.token());
  }

  HttpResponse<String> unfollow(Member me, Member other) {
    return call("DELETE", "/api/users/me/following/" + other.id(), me.token());
  }

  void befriend(Member one, Member other) {
    invite(one, other);
    assertThat(accept(other, one).statusCode()).isEqualTo(200);
  }

  HttpResponse<String> visibility(Member me, String level) {
    return send(
        "PUT", "/api/users/me/visibility", me.token(), "{\"visibility\":\"" + level + "\"}");
  }

  void lockAccount(Member member, boolean locked) {
    jdbc.update("update users set locked = ? where user_id = ?", locked, member.id());
  }
}
