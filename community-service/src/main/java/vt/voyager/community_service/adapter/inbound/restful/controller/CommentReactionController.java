package vt.voyager.community_service.adapter.inbound.restful.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.community_service.adapter.inbound.facade.ReactionFacade;
import vt.voyager.community_service.adapter.inbound.restful.Moderators;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.ReactionRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.ReactionPeopleResponse;

@RestController
@RequestMapping("/api/comments/{id}")
@RequiredArgsConstructor
public class CommentReactionController {
  private final ReactionFacade facade;

  @PutMapping("/reaction")
  public PostResponse.Reactions set(
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request,
      @PathVariable UUID id,
      @RequestBody ReactionRequest body) {
    return facade.setOnComment(
        UUID.fromString(jwt.getSubject()), Moderators.includes(request), id, body.kind());
  }

  @DeleteMapping("/reaction")
  public PostResponse.Reactions remove(
      @AuthenticationPrincipal Jwt jwt, HttpServletRequest request, @PathVariable UUID id) {
    return facade.removeFromComment(
        UUID.fromString(jwt.getSubject()), Moderators.includes(request), id);
  }

  @GetMapping("/reactions")
  public ReactionPeopleResponse people(
      @AuthenticationPrincipal Jwt jwt,
      HttpServletRequest request,
      @PathVariable UUID id,
      @RequestParam(required = false) String kind,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer size) {
    return facade.commentPeople(
        UUID.fromString(jwt.getSubject()),
        Moderators.includes(request),
        id,
        kind,
        cursor,
        size);
  }
}
