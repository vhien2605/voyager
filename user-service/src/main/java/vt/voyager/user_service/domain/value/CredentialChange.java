package vt.voyager.user_service.domain.value;

import java.time.Instant;

/** Một lần đổi hoặc đặt lại mật khẩu. */
public record CredentialChange(UserId userId, Instant at) {}
