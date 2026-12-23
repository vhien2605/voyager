package vt.voyager.user_service.domain.value;

import java.util.Locale;
import java.util.Set;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;
import vt.voyager.user_service.domain.exception.InvalidFieldException;

/** Tên duy nhất viết sau dấu @; giữ kiểu chữ người dùng gõ, so sánh theo chữ thường. */
public record Username(String value) {
  private static final Pattern RULE = Pattern.compile("[a-zA-Z][a-zA-Z0-9._]{2,29}");
  private static final Set<String> RESERVED =
      Set.of("admin", "administrator", "voyager", "support", "system", "moderator", "me", "api");
  private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";
  private static final int GENERATED_LENGTH = 10;

  public Username {
    if (value == null
        || !RULE.matcher(value).matches()
        || RESERVED.contains(value.toLowerCase(Locale.ROOT))) {
      throw new InvalidFieldException("username");
    }
  }

  /** Nhận cả khi người dùng gõ kèm dấu @. */
  public static Username of(String typed) {
    String name = typed == null ? "" : typed.strip();
    return new Username(name.startsWith("@") ? name.substring(1) : name);
  }

  public static Username generate(RandomGenerator random) {
    var name = new StringBuilder("user_");
    for (int i = 0; i < GENERATED_LENGTH; i++) {
      name.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
    }
    return new Username(name.toString());
  }

  public String key() {
    return value.toLowerCase(Locale.ROOT);
  }
}
