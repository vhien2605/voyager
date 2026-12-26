package vt.voyager.community_service.adapter.inbound.restful.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.PostWriteFacade;
import vt.voyager.community_service.adapter.inbound.facade.PublishingFacade;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.VisibilityRequest;
import vt.voyager.community_service.adapter.inbound.restful.Moderators;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.CreatePostRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.EditPostRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostResponse;

@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
public class PostWriteController {
  private final PostWriteFacade facade;
  private final PublishingFacade publishing;

  @PostMapping
  public ResponseEntity<PostResponse> create(
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request,
      @RequestBody CreatePostRequest body) {
    var result = facade.create(me(jwt), Moderators.includes(request), body);
    return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(result.post());
  }

  @PutMapping("/{id}")
  public PostResponse edit(
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request,
      @PathVariable UUID id,
      @RequestBody EditPostRequest body) {
    return facade.edit(me(jwt), Moderators.includes(request), id, body);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(
      @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, @PathVariable UUID id) {
    facade.delete(me(jwt), Moderators.includes(request), id);
  }

  @PostMapping("/{id}/publishing")
  public PostResponse retry(
      @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, @PathVariable UUID id) {
    return publishing.retry(me(jwt), Moderators.includes(request), id);
  }

  @DeleteMapping("/{id}/publishing")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void discard(
      @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, @PathVariable UUID id) {
    publishing.discard(me(jwt), Moderators.includes(request), id);
  }

  @PutMapping("/{id}/visibility")
  public PostResponse narrow(
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request,
      @PathVariable UUID id,
      @RequestBody VisibilityRequest body) {
    return publishing.narrow(me(jwt), Moderators.includes(request), id, body);
  }

  private static UUID me(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
