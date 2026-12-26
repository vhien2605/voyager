package vt.voyager.recommend_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;

/** Các từ đã tách và bỏ dấu ở community-service. */
public record SearchPostsRequest(
    @NotNull @Size(min = 1, max = 10) List<@NotBlank String> words,
    @NotNull UUID viewerId,
    @NotNull @Size(max = 10_000) List<@NotNull UUID> friendIds,
    @NotNull @Size(max = 10_000) List<@NotNull UUID> excludedAuthorIds,
    @Valid After after,
    @NotNull @Min(1) @Max(100) Integer size) {

  public record After(@NotNull Instant createdAt, @NotNull UUID id) {}
}
