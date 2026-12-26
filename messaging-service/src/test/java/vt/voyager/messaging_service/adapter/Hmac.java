package vt.voyager.messaging_service.adapter;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** HMAC-SHA256 của riêng test, để đối chiếu với chữ ký service sinh ra. */
final class Hmac {
  private Hmac() {}

  static String hex(String secret, String text) {
    try {
      var mac = Mac.getInstance("HmacSHA256");
      // Khoá rỗng không tạo được SecretKeySpec; một byte 0 cho cùng kết quả HMAC.
      var key = secret.isEmpty() ? new byte[1] : secret.getBytes(StandardCharsets.UTF_8);
      mac.init(new SecretKeySpec(key, "HmacSHA256"));
      return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException(e);
    }
  }
}
