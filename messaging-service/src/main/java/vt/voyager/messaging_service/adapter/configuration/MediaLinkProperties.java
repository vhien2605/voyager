package vt.voyager.messaging_service.adapter.configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Địa chỉ CDN và khoá ký link, dùng chung với {@code infra/cdn/}. Không có giá trị mặc định. */
@ConfigurationProperties("voyager.media-link")
public record MediaLinkProperties(String baseUrl, String secret) {
  private static final int MIN_SECRET = 32;

  public MediaLinkProperties {
    // Thiếu biến môi trường thì giá trị là chính chuỗi giữ chỗ; lỗi không được nhắc lại giá trị.
    if (secret == null || secret.length() < MIN_SECRET) {
      throw new IllegalStateException("Đặt MEDIA_LINK_SECRET, ít nhất 32 ký tự");
    }
  }

  @Override
  public String toString() {
    return "MediaLinkProperties[baseUrl=" + baseUrl + "]";
  }
}
