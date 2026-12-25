package vt.voyager.community_service.application.port.inbound;

import java.util.List;
import java.util.UUID;
import vt.voyager.community_service.application.dto.PostUploadBatch;
import vt.voyager.community_service.domain.value.NewFile;

/** Xin tải file cho bài viết: bước đầu ngoài giao dịch, bước sau trong giao dịch. */
public interface PostFilePort {
  PostUploadBatch prepareUploads(UUID me, List<NewFile> files);

  void storeUploads(PostUploadBatch batch);
}
