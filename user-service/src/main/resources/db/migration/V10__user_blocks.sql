create table user_blocks (
  blocker_id uuid        not null references users (user_id),
  blocked_id uuid        not null references users (user_id),
  created_at timestamptz not null,
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);
create index user_blocks_by_blocked on user_blocks (blocked_id);
