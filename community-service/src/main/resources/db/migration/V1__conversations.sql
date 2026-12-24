create table conversations (
  id              uuid primary key,
  kind            varchar(6)  not null check (kind in ('DIRECT', 'GROUP')),
  name            varchar(50),
  version         bigint      not null default 0,
  last_seq        bigint      not null default 0,
  last_message_at timestamptz,
  direct_low      uuid,
  direct_high     uuid,
  created_at      timestamptz not null,
  -- Mỗi cặp chỉ một cuộc trò chuyện riêng.
  unique (direct_low, direct_high),
  check (direct_low < direct_high),
  check ((direct_low is null) = (direct_high is null)),
  check ((kind = 'DIRECT') = (direct_low is not null))
);

create table conversation_members (
  conversation_id uuid        not null references conversations (id),
  user_id         uuid        not null,
  role            varchar(6)  not null check (role in ('ADMIN', 'MEMBER')),
  joined_at       timestamptz not null,
  delivered_seq   bigint      not null default 0,
  read_seq        bigint      not null default 0,
  primary key (conversation_id, user_id),
  check (read_seq >= 0 and read_seq <= delivered_seq)
);
create index conversation_members_user on conversation_members (user_id);

create table messages (
  conversation_id   uuid          not null references conversations (id),
  seq               bigint        not null,
  sender_id         uuid          not null,
  client_message_id uuid          not null,
  kind              varchar(6)    not null check (kind in ('TEXT', 'SYSTEM')),
  body              varchar(2000) not null,
  sent_at           timestamptz   not null,
  primary key (conversation_id, seq),
  unique (conversation_id, sender_id, client_message_id)
);
