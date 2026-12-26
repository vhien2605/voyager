package vt.voyager.community_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.UploadRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.UploadResponse;
import vt.voyager.community_service.application.port.inbound.PostFilePort;

@Component
@RequiredArgsConstructor
public class PostFileFacade {
  private final PostFilePort files;
  private final TransactionTemplate transactions;

  public UploadResponse requestUploads(UUID me, UploadRequest request) {
    // Ký link gọi kho nên ở ngoài giao dịch.
    var batch = files.prepareUploads(me, AttachmentFacade.newFiles(request));
    transactions.executeWithoutResult(status -> files.storeUploads(batch));
    return AttachmentFacade.response(batch.slots());
  }
}
