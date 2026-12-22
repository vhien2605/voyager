package vt.voyager.user_service.domain.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DomainExceptionTest {

  @Test
  void keepsTheCauseForTheLogAndHidesItFromTheMessage() {
    var cause = new IllegalStateException("redis:6379 refused");

    var exception = new RevocationUnavailableException(cause);

    assertThat(exception).hasCause(cause);
    assertThat(exception.getMessage()).doesNotContain("redis");
    assertThat(new EmailAlreadyUsedException().getMessage()).contains("Email");
  }
}
