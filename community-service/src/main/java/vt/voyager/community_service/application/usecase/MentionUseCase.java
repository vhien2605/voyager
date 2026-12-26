package vt.voyager.community_service.application.usecase;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.MentionInput;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.value.MarkedText;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.Mentions;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Nhắc tên trong một đoạn chữ, không cần biết đó là bài hay bình luận: người đã lưu do người gọi
 * đưa vào. Gọi ngoài giao dịch.
 */
@RequiredArgsConstructor
public class MentionUseCase {
  private static final String SOMEONE = "Người dùng Voyager";

  private final UserDirectoryPort directory;

  /**
   * @param saved người đã lưu cho đoạn chữ này; rỗng khi viết mới
   * @param inThePost người đăng và người có bình luận người viết đang thấy ở bài
   */
  public MarkedText prepare(
      Viewer writer,
      String text,
      List<Mention> saved,
      List<MentionInput> requested,
      Set<UserId> inThePost) {
    var fresh = Mentions.fresh(text, saved, asked(requested));
    var people =
        directory.require(fresh.stream().map(Mention::user).collect(Collectors.toSet()));
    var plain = new HashMap<UserId, String>();
    for (var it : fresh) {
      var user = it.user();
      var person = people.get(user);
      boolean blocked = writer.circle().blocked().contains(user);
      boolean allowed = writer.circle().friends().contains(user) || inThePost.contains(user);
      if (blocked || person == null) {
        plain.put(user, SOMEONE);
      } else if (!allowed) {
        plain.put(user, person.displayName());
      }
    }
    return Mentions.apply(text, saved, fresh, plain);
  }

  /** Cho người đọc: người đang chặn nhau với họ hoặc bị khoá chỉ còn số. */
  public Map<UUID, List<PostView.Mention>> views(
      Viewer reader, Map<UUID, List<Mention>> saved) {
    var blocked = reader.circle().blocked();
    var people =
        directory.require(
            saved.values().stream()
                .flatMap(List::stream)
                .map(Mention::user)
                .filter(it -> !blocked.contains(it))
                .collect(Collectors.toSet()));
    var views = new HashMap<UUID, List<PostView.Mention>>();
    saved.forEach(
        (source, list) ->
            views.put(
                source,
                list.stream()
                    .map(it -> new PostView.Mention(it.number(), people.get(it.user())))
                    .toList()));
    return views;
  }

  private static List<Mention> asked(List<MentionInput> requested) {
    return requested == null
        ? null
        : requested.stream()
            .map(
                it ->
                    it == null
                        ? null
                        : new Mention(
                            it.number(), it.userId() == null ? null : new UserId(it.userId())))
            .toList();
  }
}
