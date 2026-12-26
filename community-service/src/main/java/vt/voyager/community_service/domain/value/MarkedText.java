package vt.voyager.community_service.domain.value;

import java.util.List;
import java.util.Set;

/**
 * Chữ đã xét người được nhắc.
 *
 * @param text chữ sẽ lưu: chỗ không được nhắc đã thành chữ thường
 * @param counted chữ để đếm giới hạn: mỗi mention là một ký tự
 * @param mentions người của từng số còn trong chữ
 * @param added người trước đó chưa được nhắc ở đây
 */
public record MarkedText(String text, String counted, List<Mention> mentions, Set<UserId> added) {

  /** Chữ sẽ lưu, theo kết quả kiểm {@link #counted}: trống khi bản kiểm trả rỗng. */
  public String body(String checked) {
    return checked.isEmpty() ? "" : text;
  }
}
