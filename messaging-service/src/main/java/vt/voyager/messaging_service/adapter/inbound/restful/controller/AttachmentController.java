package vt.voyager.messaging_service.adapter.inbound.restful.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.messaging_service.adapter.inbound.facade.AttachmentFacade;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.request.UploadRequest;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.GalleryResponse;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.UploadResponse;

@RestController
@RequestMapping("/api/conversations/{id}/attachments")
@RequiredArgsConstructor
public class AttachmentController {
  private final AttachmentFacade facade;

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public UploadResponse requestUploads(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @RequestBody UploadRequest body) {
    return facade.requestUploads(UUID.fromString(jwt.getSubject()), id, body);
  }

  @GetMapping
  public GalleryResponse list(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID id,
      @RequestParam(required = false) String cursor,
      @RequestParam(required = false) Integer size) {
    return facade.list(UUID.fromString(jwt.getSubject()), id, cursor, size);
  }
}
