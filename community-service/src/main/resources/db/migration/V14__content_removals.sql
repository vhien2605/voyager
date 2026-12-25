-- Bản ghi mỗi lần kiểm duyệt viên gỡ nội dung: không có chữ hay file.
create table content_removals (
  id           uuid        primary key,
  moderator_id uuid        not null,
  author_id    uuid        not null,
  content_kind varchar(7)  not null check (content_kind in ('POST', 'COMMENT')),
  content_id   uuid        not null,
  content_at   timestamptz not null,
  removed_at   timestamptz not null
);
