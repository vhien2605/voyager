package vt.voyager.place_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static vt.voyager.place_service.domain.value.CriteriaSet.HOTEL;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vt.voyager.place_service.domain.value.PlaceCategory;

/** TC-019, D28: chữ của nhận xét không ra log hay outbox. Phần gỡ thêm ở task sau. */
@ExtendWith(OutputCaptureExtension.class)
class ReviewLogIntegrationTest extends ReviewTestSupport {
  private static final String MARK = "dauvetrieng7391";

  @Test
  void chuCuaNhanXetKhongRaNgoai(CapturedOutput output) {
    var me = member();
    var place = place(PlaceCategory.HOTEL);
    var body = draft(place, HOTEL, 4);
    body.put("comment", "Nhận xét " + MARK);
    var id = body(post(me, body)).path("id").asString();
    var next = edit(0, HOTEL, 3);
    next.put("comment", "Sửa lại " + MARK);
    assertThat(put(me, id, next).statusCode()).isEqualTo(200);

    next.put("comment", MARK.repeat(200));
    assertThat(put(me, id, next).statusCode()).isEqualTo(400);
    assertThat(send("PUT", "/api/reviews/" + id, me.token(), "{\"comment\":\"" + MARK).statusCode())
        .isEqualTo(400);
    next.put("comment", "Lỗi database " + MARK);
    next.put("version", 1);
    // Ràng buộc tạm để PostgreSQL trả lỗi có kèm cả dòng đang ghi.
    jdbc.execute("alter table reviews add constraint tam check (version < 2) not valid");
    try {
      var failed = put(me, id, next);
      assertThat(outcome(failed)).isEqualTo("503 DEPENDENCY_UNAVAILABLE");
      assertThat(failed.body()).doesNotContain(MARK);
    } finally {
      jdbc.execute("alter table reviews drop constraint tam");
    }
    assertThat(delete(me, id).statusCode()).isEqualTo(204);

    assertThat(output.getAll()).doesNotContain(MARK);
    assertThat(count("select count(*) from outbox_events where payload like ?", "%" + MARK + "%"))
        .isZero();
  }
}
