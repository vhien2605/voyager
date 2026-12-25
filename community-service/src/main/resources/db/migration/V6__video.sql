-- Lượt gửi video của từng người cho giới hạn 20 video một ngày. Không có khoá ngoại: thu hồi tin,
-- xoá nhóm không trả lại lượt, nên dòng ở đây sống riêng tới khi job dọn.
create table video_sends (
  attachment_id uuid        primary key,
  owner_id      uuid        not null,
  requested_at  timestamptz not null,
  sent_at       timestamptz
);

create index video_sends_owner on video_sends (owner_id, requested_at);
