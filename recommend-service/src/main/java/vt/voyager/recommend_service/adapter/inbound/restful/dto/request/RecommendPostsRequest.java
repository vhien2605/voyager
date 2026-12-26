package vt.voyager.recommend_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Tín hiệu của một người; tắt cá nhân hoá thì các danh sách tín hiệu và bài cần loại đều rỗng. */
public record RecommendPostsRequest(
    @NotNull @Size(max = 8) List<@NotNull String> interests,
    @NotNull @Size(max = 5) List<@NotNull String> styles,
    @NotNull @Size(max = 100) List<@NotNull String> hashtags,
    @NotNull @Size(max = 100) List<@NotNull UUID> authors,
    @NotNull @Size(max = 2_000) List<@NotNull UUID> friendPosts,
    @NotNull @Size(max = 10_000) List<@NotNull UUID> excludedAuthorIds,
    @NotNull @Size(max = 10_000) List<@NotNull UUID> excludedPostIds,
    @NotNull @Min(1) @Max(500) Integer size) {}
