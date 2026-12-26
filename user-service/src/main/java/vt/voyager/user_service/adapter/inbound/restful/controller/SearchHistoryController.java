package vt.voyager.user_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.user_service.adapter.inbound.facade.SearchHistoryFacade;
import vt.voyager.user_service.adapter.inbound.restful.dto.request.SearchTextRequest;
import vt.voyager.user_service.adapter.inbound.restful.dto.response.SearchHistoryResponse;

/** Chỉ đọc và xoá được lịch sử của chính mình: mã User luôn lấy từ token. */
@RestController
@RequestMapping("/api/users/me/searches")
@RequiredArgsConstructor
public class SearchHistoryController {
  private final SearchHistoryFacade facade;

  @GetMapping
  public SearchHistoryResponse list(@AuthenticationPrincipal Jwt jwt) {
    return facade.list(me(jwt));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void record(
      @AuthenticationPrincipal Jwt jwt, @RequestBody SearchTextRequest request) {
    facade.record(me(jwt), request.text());
  }

  @DeleteMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteAll(@AuthenticationPrincipal Jwt jwt) {
    facade.deleteAll(me(jwt));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    facade.delete(me(jwt), id);
  }

  private static UUID me(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
