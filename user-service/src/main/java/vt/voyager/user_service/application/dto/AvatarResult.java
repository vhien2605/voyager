package vt.voyager.user_service.application.dto;

import vt.voyager.user_service.domain.aggregate.Avatar;

public record AvatarResult(String status, String url512, String url128, String error) {
  public static AvatarResult from(Avatar avatar) {
    return new AvatarResult(
        avatar.status().name(), avatar.url512(), avatar.url128(), avatar.error());
  }
}
