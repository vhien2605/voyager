-- Chỉ thêm cột cho phép null hoặc có mặc định, để bản cũ vẫn chạy được trên schema này (rollback).
alter table conversations
  add column created_by uuid,
  add column client_request_id uuid,
  -- Cùng một yêu cầu tạo gửi lại, kể cả song song, chỉ ra một nhóm.
  add constraint conversations_creation unique (created_by, client_request_id),
  add constraint conversations_creation_whole
    check ((created_by is null) = (client_request_id is null)),
  add constraint conversations_name_of_groups check ((kind = 'GROUP') = (name is not null)),
  add constraint conversations_direct_without_creator
    check (kind = 'GROUP' or created_by is null);

-- Thứ tự vào nhóm, không dựa vào đồng hồ: số của System line đưa vào, rồi thứ tự được chọn.
alter table conversation_members
  add column joined_seq bigint not null default 0,
  add column joined_position int not null default 0;
create unique index conversation_members_admin
  on conversation_members (conversation_id)
  where role = 'ADMIN';

-- Tên nhóm của CREATED và RENAMED nằm ở body, các dòng khác để body rỗng.
alter table messages
  add column action varchar(10),
  add column subjects uuid[],
  add column new_admin uuid,
  add constraint messages_action_of_system check ((kind = 'SYSTEM') = (action is not null));
