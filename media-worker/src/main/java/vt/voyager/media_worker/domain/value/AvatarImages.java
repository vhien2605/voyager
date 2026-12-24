package vt.voyager.media_worker.domain.value;

/** Hai cỡ JPEG đã xoay đúng chiều và không còn metadata. */
public record AvatarImages(byte[] large, byte[] small) {}
