package vt.voyager.user_service.adapter.inbound.restful.dto.response;

/** Không kèm trạng thái xử lý và lý do lỗi, đó là việc riêng của chủ ảnh. */
public record PublicAvatarResponse(String url512, String url128) {}
