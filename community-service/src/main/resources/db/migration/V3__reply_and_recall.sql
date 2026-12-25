-- reply_to_seq không có khoá ngoại: tin không bị xoá lẻ; story sau xoá cả nhóm bằng một câu lệnh
-- và khoá ngoại tự tham chiếu sẽ làm câu đó chậm.
alter table messages
  add column reply_to_seq bigint,
  add column recalled_at timestamptz,
  add constraint messages_recalled_without_text check (recalled_at is null or body = '');
