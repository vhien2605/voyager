package vt.voyager.recommend_service.adapter.inbound.restful.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record SearchHashtagsRequest(
    @NotBlank @Size(max = 100) String prefix,
    @NotNull @Size(max = 10_000) List<@NotNull String> excludedTags,
    @NotNull @Min(1) @Max(100) Integer size) {}
