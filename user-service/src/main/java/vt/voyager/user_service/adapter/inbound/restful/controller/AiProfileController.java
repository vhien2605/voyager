package vt.voyager.user_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.facade.AiProfileFacade;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.AiProfileResponse;

@RestController
@RequiredArgsConstructor
public class AiProfileController {
  private final AiProfileFacade facade;

  @GetMapping("/api/ai/users/{userId}/profile")
  public AiProfileResponse profile(@PathVariable UUID userId) {
    return facade.getProfile(userId);
  }
}
