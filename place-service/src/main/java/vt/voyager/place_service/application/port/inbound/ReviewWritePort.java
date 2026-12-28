package vt.voyager.place_service.application.port.inbound;

import vt.voyager.place_service.application.dto.PendingReview;
import vt.voyager.place_service.application.dto.ReviewDraft;
import vt.voyager.place_service.application.dto.ReviewForm;
import vt.voyager.place_service.application.dto.SavedReview;
import vt.voyager.place_service.domain.aggregate.Review;
import vt.voyager.place_service.domain.value.PlaceId;
import vt.voyager.place_service.domain.value.ReviewId;
import vt.voyager.place_service.domain.value.UserId;

/** Bước kiểm chạy ngoài giao dịch; mọi phương thức ghi phải được gọi trong một giao dịch. */
public interface ReviewWritePort {
  PendingReview check(UserId author, ReviewId id, PlaceId placeId, ReviewForm form);

  SavedReview create(PendingReview pending);

  ReviewDraft checkEdit(UserId editor, ReviewId id, ReviewForm form);

  Review edit(UserId editor, ReviewId id, long seenVersion, ReviewDraft draft);

  void chooseAi(UserId chooser, ReviewId id, Boolean allowed, Integer noticeVersion);

  void delete(UserId deleter, ReviewId id);
}
