create table message_attachments (
  id                    uuid         primary key,
  -- Không có khoá ngoại: story xoá nhóm phải tự xoá file (và xin xoá trên RustFS) trước.
  conversation_id       uuid         not null,
  seq                   bigint,
  position              int,
  owner_id              uuid         not null,
  kind                  varchar(5)   not null check (kind in ('IMAGE', 'VIDEO')),
  status                varchar(10)  not null
    check (status in ('UPLOADING', 'PROCESSING', 'READY', 'FAILED')),
  object_key            varchar(100) not null,
  asset_id              uuid,
  width                 int,
  height                int,
  duration_ms           int,
  error_code            varchar(20),
  created_at            timestamptz  not null,
  processing_started_at timestamptz,
  -- Chưa gửi thì chưa thuộc tin nào; đã gửi thì có đủ số tin và thứ tự.
  check ((status = 'UPLOADING') = (seq is null)),
  check ((seq is null) = (position is null))
);

-- Đọc file của một trang tin, của trích dẫn, dòng cuối danh sách, thu hồi và trang xem lại ảnh.
create index message_attachments_message
  on message_attachments (conversation_id, seq desc, position desc)
  where seq is not null;

-- Job hằng giờ: chỉ các dòng còn dở dang, tìm theo tuổi.
create index message_attachments_unfinished
  on message_attachments (status, created_at)
  where status in ('UPLOADING', 'PROCESSING');

-- Kết quả xử lý file tới hai lần chỉ được áp dụng một lần.
create table inbox_messages (
  event_id    uuid        primary key,
  received_at timestamptz not null default now()
);
