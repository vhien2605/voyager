package vt.voyager.recommend_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** {@code text} đã bỏ dấu ở user-service. */
public record SearchPeopleRequest(
    @NotNull String text,
    @NotNull @Size(max = 10_000) List<@NotNull UUID> excludedUserIds,
    @NotNull @Min(0) @Max(10_000) Integer from,
    @NotNull @Min(1) @Max(100) Integer size) {

  /** Elasticsearch không trả quá kết quả thứ 10.000. */
  @AssertTrue
  public boolean isWithinWindow() {
    return from == null || size == null || (long) from + size <= 10_000;
  }
}
