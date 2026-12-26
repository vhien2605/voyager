package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** TC-009: hàng mã bài, và hai nơi ghi cùng một bài. */
class PostCopyRaceTest extends PostTestSupport {

  private FakeCommunityService.Post copied(String text) {
    var post = COMMUNITY.add(new FakeCommunityService.Post().text(text));
    postChanged(post.id, post.version);
    await("đã chép", () -> peopleOf(post.id) == post.people);
    return post;
  }

  @Test
  void theFourEventTypesRefreshTheCopy() {
    var post = copied("bài đông vui");

    int people = 0;
    for (String type :
        new String[] {
          "post.reaction.changed", "post.comment.created", "post.comment.deleted"
        }) {
      int expected = ++people;
      post.people = expected;
      postEvent(type, post.id);
      await(type, () -> peopleOf(post.id) == expected);
    }
  }

  @Test
  void onlyThePostChangedEventRemovesTheCopyOfAGonePost() {
    var post = copied("sắp xoá");
    var other = copied("còn lại");
    COMMUNITY.posts.remove(post.id);

    postEvent("post.reaction.changed", post.id);
    other.people = 1;
    postEvent("post.reaction.changed", other.id);
    await("đã qua event trước", () -> peopleOf(other.id) == 1);
    assertThat(peopleOf(post.id)).isZero();

    postChanged(post.id, post.version + 1);
    await("bản sao mất", () -> peopleOf(post.id) == -1);
  }

  @Test
  void aLateOlderDeleteOrTextDoesNotReplaceANewerCopy() {
    var post = copied("bản một");
    post.version = 5;
    post.text = "bản năm";
    postChanged(post.id, 5);
    await("bản năm", () -> found("nam").contains(post.id));

    // Nguồn trả lời muộn: bài như đã mất ở phiên bản 3, rồi chữ của phiên bản 4.
    COMMUNITY.posts.remove(post.id);
    postChanged(post.id, 3);
    var marker = copied("đánh dấu");
    COMMUNITY.add(post);
    post.version = 4;
    post.text = "bản bốn";
    postChanged(post.id, 4);
    marker.people = 2;
    postEvent("post.reaction.changed", marker.id);
    await("đã qua", () -> peopleOf(marker.id) == 2);

    assertThat(found("nam")).containsExactly(post.id);
    assertThat(found("bon")).isEmpty();
  }

  @Test
  void twoWritersOfTheSamePostNeverLeaveAnOlderNumberOfPeople() {
    var posts = new ArrayList<FakeCommunityService.Post>();
    for (int i = 0; i < 5; i++) {
      posts.add(copied("tranh chấp " + i));
    }
    for (int round = 1; round <= 40; round++) {
      for (var post : posts) {
        post.people = round;
        postEvent("post.reaction.changed", post.id);
        command(post);
      }
    }

    for (var post : posts) {
      await("số mới nhất", () -> peopleOf(post.id) == 40);
    }
    await("hết việc", () -> depth(POSTS) == 0 && depth(PUBLISHING) == 0);
    for (UUID id : posts.stream().map(it -> it.id).toList()) {
      assertThat(peopleOf(id)).isEqualTo(40);
    }
  }
}
