package vt.voyager.place_service.adapter.inbound.restful.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vt.voyager.place_service.adapter.inbound.facade.ReviewPhotoFacade;
import vt.voyager.place_service.adapter.inbound.restful.dto.request.PhotoUploadRequest;
import vt.voyager.place_service.adapter.inbound.restful.dto.response.PhotoUploadResponse;

@RestController
@RequiredArgsConstructor
public class ReviewPhotoController {
  private final ReviewPhotoFacade facade;

  @PostMapping("/api/reviews/photos")
  @ResponseStatus(HttpStatus.CREATED)
  public PhotoUploadResponse requestUploads(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PhotoUploadRequest request) {
    return facade.requestUploads(UUID.fromString(jwt.getSubject()), request);
  }
}
