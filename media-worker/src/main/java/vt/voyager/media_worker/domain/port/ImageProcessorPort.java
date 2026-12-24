package vt.voyager.media_worker.domain.port;

import vt.voyager.media_worker.domain.value.AvatarImages;

public interface ImageProcessorPort {
  AvatarImages process(byte[] original);
}
