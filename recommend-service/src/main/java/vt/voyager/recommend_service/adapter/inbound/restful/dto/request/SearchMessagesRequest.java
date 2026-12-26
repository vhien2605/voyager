package vt.voyager.recommend_service.adapter.inbound.restful.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Từ khoá đi trong thân, không nằm trên địa chỉ; luật của nó ở {@code SearchTerm}. */
public record SearchMessagesRequest(
    String query,
    @NotNull @Size(max = 10_000) List<@NotNull UUID> conversationIds,
    @Valid After after,
    @NotNull @Min(1) @Max(50) Integer size) {

  public record After(@NotNull Instant sentAt, @NotNull UUID conversationId, @NotNull Long seq) {}
}
