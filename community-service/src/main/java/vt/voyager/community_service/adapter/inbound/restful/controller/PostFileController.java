package vt.voyager.community_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.PostFileFacade;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.UploadRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.UploadResponse;

@RestController
@RequestMapping("/api/posts/attachments")
@RequiredArgsConstructor
public class PostFileController {
  private final PostFileFacade facade;

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public UploadResponse requestUploads(
      @AuthenticationPrincipal Jwt jwt, @RequestBody UploadRequest body) {
    return facade.requestUploads(UUID.fromString(jwt.getSubject()), body);
  }
}
