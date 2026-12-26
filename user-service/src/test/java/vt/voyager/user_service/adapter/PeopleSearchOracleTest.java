package vt.voyager.user_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import vt.voyager.user_service.application.port.outbound.PublicProfileQueryPort;
import vt.voyager.user_service.domain.value.UserId;

/** TC-026: câu SQL là chuẩn đối chiếu của chỉ mục người bên recommend-service. */
class PeopleSearchOracleTest extends ApiTestSupport {
  private final PeopleDataset data = PeopleDataset.load();

  @Autowired JdbcTemplate jdbc;
  @Autowired PublicProfileQueryPort people;

  @BeforeEach
  void fill() {
    jdbc.execute("truncate users cascade");
    data.insert(jdbc);
  }

  @AfterEach
  void leaveNothing() {
    jdbc.execute("truncate users cascade");
  }

  @Test
  void theNamesAreFoldedAsTheSharedDataSays() {
    for (var person : data.people()) {
      assertThat(people.fold(person.name())).as(person.name()).isEqualTo(person.key());
    }
    for (var it : data.cases()) {
      assertThat(people.fold(it.text())).as(it.text()).isEqualTo(it.key());
    }
  }

  @Test
  void theSqlGivesTheSharedOrderPageByPage() {
    var viewer = new UserId(UUID.randomUUID());
    for (int size : new int[] {3, 20}) {
      for (var it : data.cases()) {
        var found = new ArrayList<UUID>();
        int before;
        do {
          before = found.size();
          people.search(viewer, it.text(), before, size).forEach(p -> found.add(p.userId().value()));
        } while (found.size() - before == size);

        assertThat(found).as("'%s' trang %d", it.text(), size).containsExactlyElementsOf(it.ids());
      }
    }
  }
}
