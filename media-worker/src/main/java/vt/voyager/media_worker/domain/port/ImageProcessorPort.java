package vt.voyager.media_worker.domain.port;

import vt.voyager.media_worker.domain.value.AvatarImages;
import vt.voyager.media_worker.domain.value.PictureImages;

public interface ImageProcessorPort {
  AvatarImages process(byte[] original);

  PictureImages processPicture(byte[] original);
}
