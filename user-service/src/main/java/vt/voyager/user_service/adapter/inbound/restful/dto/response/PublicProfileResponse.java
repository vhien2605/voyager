package vt.voyager.user_service.adapter.inbound.restful.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.UUID;

/** Phần không được xem thì không có mặt trong JSON; {@code styles} có mặt nghĩa là được xem đủ. */
public record PublicProfileResponse(
    UUID userId,
    String username,
    String displayName,
    PublicAvatarResponse avatar,
    String relationship,
    boolean following,
    @JsonInclude(JsonInclude.Include.NON_NULL) String bio,
    @JsonInclude(JsonInclude.Include.NON_NULL) String location,
    @JsonInclude(JsonInclude.Include.NON_NULL) List<String> styles,
    @JsonInclude(JsonInclude.Include.NON_NULL) List<String> interests) {}
