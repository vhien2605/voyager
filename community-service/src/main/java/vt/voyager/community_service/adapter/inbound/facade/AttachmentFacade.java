package vt.voyager.community_service.adapter.inbound.facade;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.UploadRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.GalleryResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.UploadResponse;
import vt.voyager.community_service.application.port.inbound.AttachmentPort;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.GalleryCursor;
import vt.voyager.community_service.domain.value.NewFile;
import java.util.List;
import vt.voyager.community_service.application.dto.UploadSlot;

@Component
@RequiredArgsConstructor
public class AttachmentFacade {
  private final AttachmentPort attachments;
  private final TransactionTemplate transactions;
  private final MediaLinks links;

  public UploadResponse requestUploads(UUID me, UUID conversation, UploadRequest request) {
    var batch = attachments.prepareUploads(me, conversation, newFiles(request));
    transactions.executeWithoutResult(status -> attachments.storeUploads(batch));
    return response(batch.slots());
  }

  static List<NewFile> newFiles(UploadRequest request) {
    return request.files() == null
        ? null
        : request.files().stream()
            .map(it -> it == null ? null : new NewFile(it.kind(), it.contentType(), it.size()))
            .toList();
  }

  static UploadResponse response(List<UploadSlot> slots) {
    return new UploadResponse(
        slots.stream()
            .map(
                it ->
                    new UploadResponse.Slot(it.attachmentId(), it.uploadUrl(), it.expiresAt()))
            .toList());
  }

  public GalleryResponse list(UUID me, UUID conversation, String cursor, Integer size) {
    var gallery =
        attachments.list(me, conversation, cursor == null ? null : decode(cursor), size);
    return new GalleryResponse(
        gallery.items().stream()
            .map(it -> new GalleryResponse.Item(it.seq(), links.attachment(it.attachment())))
            .toList(),
        gallery.next() == null ? null : encode(gallery.next()));
  }

  public void ready(
      UUID eventId,
      UUID attachmentId,
      UUID assetId,
      Integer width,
      Integer height,
      Integer durationMs) {
    transactions.executeWithoutResult(
        status ->
            attachments.ready(eventId, attachmentId, assetId, width, height, durationMs));
  }

  public void failed(UUID eventId, UUID attachmentId, AttachmentError error) {
    transactions.executeWithoutResult(
        status -> attachments.failed(eventId, attachmentId, error));
  }

  /** Mỗi lô một giao dịch, tới khi hết việc. */
  public void cleanUp() {
    while (Boolean.TRUE.equals(transactions.execute(status -> attachments.cleanUp()))) {
      // Còn lô đầy thì làm tiếp.
    }
  }

  // Con trỏ trang: base64 của "số tin:thứ tự". Chỉ nhận đúng chuỗi mà encode sinh ra.
  private static String encode(GalleryCursor cursor) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(
            (cursor.seq() + ":" + cursor.position()).getBytes(StandardCharsets.US_ASCII));
  }

  private static GalleryCursor decode(String text) {
    try {
      var parts =
          new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII).split(":", 2);
      if (parts.length == 2) {
        var cursor = new GalleryCursor(Long.parseLong(parts[0]), Integer.parseInt(parts[1]));
        if (cursor.seq() > 0 && cursor.position() > 0 && encode(cursor).equals(text)) {
          return cursor;
        }
      }
    } catch (IllegalArgumentException e) {
      // Base64 hoặc số sai dạng: rơi xuống lỗi chung.
    }
    throw new InvalidFieldException("cursor");
  }
}
