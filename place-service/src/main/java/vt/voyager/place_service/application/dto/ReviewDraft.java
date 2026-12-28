package vt.voyager.place_service.application.dto;

import java.util.List;
import vt.voyager.place_service.domain.value.AiChoice;
import vt.voyager.place_service.domain.value.CriterionScores;
import vt.voyager.place_service.domain.value.PhotoId;
import vt.voyager.place_service.domain.value.ReviewComment;
import vt.voyager.place_service.domain.value.ReviewTags;
import vt.voyager.place_service.domain.value.VisitMonth;

/** Nội dung đã hợp lệ, chuyển từ bước kiểm sang bước ghi. */
public record ReviewDraft(
    CriterionScores scores,
    ReviewComment comment,
    ReviewTags tags,
    VisitMonth visitedMonth,
    AiChoice aiChoice,
    List<PhotoId> photos) {}
