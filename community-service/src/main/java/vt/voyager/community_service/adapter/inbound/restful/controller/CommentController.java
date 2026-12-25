package vt.voyager.community_service.adapter.inbound.restful.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.CommentFacade;
import vt.voyager.community_service.adapter.inbound.restful.Moderators;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.CommentingRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.CreateCommentRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.UpdateCommentRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.CommentPageResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.CommentResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.CommentThreadResponse;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class CommentController {
  private final CommentFacade facade;

  @GetMapping("/posts/{id}/comments")
  public CommentPageResponse roots(
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request,
      @PathVariable UUID id,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer size) {
    return facade.roots(me(jwt), Moderators.includes(request), id, cursor, size);
  }

  @PostMapping("/posts/{id}/comments")
  public ResponseEntity<CommentResponse> create(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody CreateCommentRequest body) {
    var sent =
        facade.create(
            me(jwt),
            id,
            body.clientCommentId(),
            body.replyToId(),
            body.text(),
            body.attachmentId(),
            body.mentions());
    return ResponseEntity.status(sent.created() ? HttpStatus.CREATED : HttpStatus.OK)
        .body(sent.comment());
  }

  @PutMapping("/posts/{id}/commenting")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void commenting(
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request,
      @PathVariable UUID id,
      @Valid @RequestBody CommentingRequest body) {
    facade.setCommenting(me(jwt), Moderators.includes(request), id, body.open());
  }

  @GetMapping("/comments/{id}")
  public CommentThreadResponse get(
      @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, @PathVariable UUID id) {
    return facade.get(me(jwt), Moderators.includes(request), id);
  }

  @GetMapping("/comments/{id}/replies")
  public CommentPageResponse replies(
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request,
      @PathVariable UUID id,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer size) {
    return facade.replies(me(jwt), Moderators.includes(request), id, cursor, size);
  }

  @PutMapping("/comments/{id}")
  public CommentResponse edit(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @Valid @RequestBody UpdateCommentRequest body) {
    return facade.edit(
        me(jwt), id, body.version(), body.text(), body.attachmentId(), body.mentions());
  }

  @DeleteMapping("/comments/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    facade.remove(me(jwt), id);
  }

  private static UUID me(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
