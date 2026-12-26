package vt.voyager.messaging_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.messaging_service.adapter.inbound.facade.SearchFacade;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.request.SearchRequest;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.SearchResponse;

@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class SearchController {
  private final SearchFacade facade;

  /** POST để từ khoá không nằm trong đường dẫn hay log. */
  @PostMapping("/search")
  public SearchResponse search(
      @AuthenticationPrincipal Jwt jwt, @RequestBody SearchRequest body) {
    return facade.search(
        UUID.fromString(jwt.getSubject()), body.q(), body.conversationId(), body.cursor());
  }
}
