package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.user_service.domain.port.PairLockPort;
import vt.voyager.user_service.domain.value.UserId;

/** SP-2: chờ khoá quá 2 giây thì trả 409, kết nối về pool còn dùng được. */
class LockTimeoutIntegrationTest extends SocialTestSupport {
  @Autowired TransactionTemplate transaction;
  @Autowired PairLockPort pairs;

  @Test
  void aStuckPairLockAnswersConflictInsteadOfWaiting() throws Exception {
    var an = member();
    var binh = member();

    assertGivesUp(
        () -> pairs.lock(new UserId(an.id()), new UserId(binh.id())), () -> follow(an, binh));

    assertThat(follow(an, binh).statusCode()).isEqualTo(200);
  }

  @Test
  void aStuckRowLockAnswersConflictToo() throws Exception {
    var an = member();
    var binh = member();

    assertGivesUp(
        () ->
            jdbc.queryForList("select 1 from users where user_id = ? for update", an.id()),
        () -> invite(an, binh));

    assertThat(invite(an, binh).statusCode()).isEqualTo(200);
  }

  private void assertGivesUp(Runnable hold, Supplier<HttpResponse<String>> request) {
    transaction.executeWithoutResult(
        status -> {
          hold.run();
          long start = System.nanoTime();
          var waiting = CompletableFuture.supplyAsync(request);
          var answer = waiting.orTimeout(10, TimeUnit.SECONDS).join();
          long ms = (System.nanoTime() - start) / 1_000_000;

          System.out.println("SP-2 trả lời sau " + ms + "ms");
          assertThat(answer.statusCode()).as(answer.body()).isEqualTo(409);
          assertThat(answer.body()).contains("\"code\":\"CONFLICT\"");
          assertThat(ms).isBetween(1_900L, 4_000L);
        });
    assertThat(
            jdbc.queryForObject(
                "select count(*) from pg_stat_activity"
                    + " where state like 'idle in transaction%' and datname = current_database()",
                Integer.class))
        .isZero();
  }
}
