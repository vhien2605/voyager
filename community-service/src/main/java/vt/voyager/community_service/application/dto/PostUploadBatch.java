package vt.voyager.community_service.application.dto;

import java.util.List;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.UserId;

/** Link đã ký ở ngoài giao dịch, chờ ghi. {@code kinds} cùng thứ tự với {@code slots}. */
public record PostUploadBatch(UserId owner, List<AttachmentKind> kinds, List<UploadSlot> slots) {}
